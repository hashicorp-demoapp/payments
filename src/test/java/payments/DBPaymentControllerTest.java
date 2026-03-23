package payments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import javax.persistence.EntityManager;

import org.junit.Before;
import org.junit.Test;
import java.lang.reflect.Field;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.dao.DataIntegrityViolationException;

import database.DBPayment;
import database.DBPaymentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.opentracing.Span;
import io.opentracing.Tracer;

public class DBPaymentControllerTest {

    @Mock
    private DBPaymentRepository repo;

    @Mock
    private EntityManager entityManager;

    @Mock
    private Tracer tracer;

    @Mock
    private Span span;

    @InjectMocks
    private DBPaymentController controller;

    private PaymentRequest request;
    private MeterRegistry meterRegistry;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        
        // Setup mock tracer
        Tracer.SpanBuilder spanBuilder = mock(Tracer.SpanBuilder.class);
        when(tracer.buildSpan(anyString())).thenReturn(spanBuilder);
        when(spanBuilder.start()).thenReturn(span);
        
        // Setup meter registry using reflection (it's private)
        meterRegistry = new SimpleMeterRegistry();
        Field meterRegistryField = DBPaymentController.class.getDeclaredField("meterRegistry");
        meterRegistryField.setAccessible(true);
        meterRegistryField.set(controller, meterRegistry);
        
        // Setup request
        request = new PaymentRequest();
        request.setName("Test User");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");
    }

    // ==================== NEW PAYMENT TESTS ====================

    @Test
    public void testNewPayment_WithIdempotencyKey() {
        // Given
        String idempotencyKey = "test-key-001";
        
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setIdempotencyKey(idempotencyKey);
            payment.setName(request.getName());
            payment.setNumber("encrypted-number");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(request, idempotencyKey);

        // Then
        assertNotNull(response);
        assertEquals("1", response.getId());
        assertEquals("Payment processed successfully, card details returned for demo purposes, not for production", 
                response.getMessage());
        verify(repo).findByIdempotencyKey(idempotencyKey);
        verify(repo).saveAndFlush(any(DBPayment.class));
        verify(entityManager).clear();
        verify(span).finish();  // Span should be finished
    }

    @Test
    public void testNewPayment_WithoutIdempotencyKey() {
        // Given
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setName(request.getName());
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(request, null);

        // Then
        assertNotNull(response);
        assertEquals("1", response.getId());
        verify(repo, never()).findByIdempotencyKey(anyString());
        verify(repo).saveAndFlush(any(DBPayment.class));
        verify(span).finish();  // Span should be finished
    }

    @Test
    public void testNewPayment_WithEmptyIdempotencyKey() {
        // Given
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setName(request.getName());
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When - empty string should be treated as no key
        PaymentResponse response = controller.pay(request, "");

        // Then
        assertNotNull(response);
        verify(repo, never()).findByIdempotencyKey(anyString());
        verify(repo).saveAndFlush(any(DBPayment.class));
    }

    // ==================== DUPLICATE PAYMENT TESTS ====================

    @Test
    public void testDuplicatePayment_ReturnsExisting() {
        // Given
        String idempotencyKey = "duplicate-key-001";
        DBPayment existingPayment = new DBPayment();
        existingPayment.setId(1L);
        existingPayment.setIdempotencyKey(idempotencyKey);
        existingPayment.setName("Original User");
        existingPayment.setType("visa");
        existingPayment.setNumber("encrypted-card-number");
        existingPayment.setExpiry("12/25");
        existingPayment.setCvc("123");

        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existingPayment));

        // When - send different request data with same idempotency key
        request.setName("Different User");
        request.setType("mastercard");
        PaymentResponse response = controller.pay(request, idempotencyKey);

        // Then
        assertNotNull(response);
        assertEquals("1", response.getId());
        assertEquals("Payment processed successfully (idempotent), card details returned for demo purposes, not for production",
                response.getMessage());
        // Should return consistent data from stored payment
        assertEquals("encrypted-card-number", response.getCiphertext());
        assertEquals("encrypted-card-number", response.getPlaintext());
        
        // Should not save new payment
        verify(repo, never()).saveAndFlush(any(DBPayment.class));
        // Note: span is NOT started/finished for early idempotent hits (span created after check)
    }

    // ==================== CONCURRENT REQUEST TESTS ====================

    @Test
    public void testConcurrentRequest_DataIntegrityViolation() {
        // Given - first check returns empty (race condition)
        String idempotencyKey = "concurrent-key-001";
        DBPayment existingPayment = new DBPayment();
        existingPayment.setId(1L);
        existingPayment.setIdempotencyKey(idempotencyKey);
        existingPayment.setNumber("encrypted-card");

        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty())  // First check - not found
            .thenReturn(Optional.of(existingPayment));  // After exception - found
        
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new DataIntegrityViolationException("Duplicate key"));

        // When
        PaymentResponse response = controller.pay(request, idempotencyKey);

        // Then
        assertNotNull(response);
        assertEquals("1", response.getId());
        assertEquals("Payment processed successfully (idempotent), card details returned for demo purposes, not for production",
                response.getMessage());
        verify(span).finish();  // Span should be finished
    }

    @Test(expected = DataIntegrityViolationException.class)
    public void testDataIntegrityViolation_NoKeyFound() {
        // Given - constraint violation but key not found (shouldn't happen)
        String idempotencyKey = "weird-key-001";
        
        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new DataIntegrityViolationException("Duplicate key"));

        // When - should rethrow exception
        controller.pay(request, idempotencyKey);
    }

    // ==================== EDGE CASE TESTS ====================

    @Test
    public void testNullRequestFields_WithIdempotencyKey() {
        // Given - minimal request (with validation, this would fail in real app)
        PaymentRequest minimalRequest = new PaymentRequest();
        minimalRequest.setName("Test");
        minimalRequest.setType("visa");
        minimalRequest.setNumber("4111-1111-1111-1111");
        minimalRequest.setExpiry("12/25");
        minimalRequest.setCvc("123");
        
        String idempotencyKey = "minimal-key";

        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(2L);
            return payment;
        });
        when(repo.findById(2L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(2L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(minimalRequest, idempotencyKey);

        // Then
        assertNotNull(response);
        assertEquals("2", response.getId());
    }

    @Test
    public void testIdempotencyKey_Preservation() {
        // Given
        String idempotencyKey = "preserve-key-001";
        
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            // Verify the idempotency key is set on the entity
            assertEquals(idempotencyKey, payment.getIdempotencyKey());
            payment.setId(3L);
            return payment;
        });
        when(repo.findById(3L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(3L);
            payment.setIdempotencyKey(idempotencyKey);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        controller.pay(request, idempotencyKey);

        // Then - verify was called
        verify(repo).saveAndFlush(any(DBPayment.class));
    }

    @Test
    public void testMultipleCalls_SameKey() {
        // Given
        String idempotencyKey = "multi-key";
        DBPayment existingPayment = new DBPayment();
        existingPayment.setId(5L);
        existingPayment.setNumber("encrypted");

        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty())      // First call - not found
            .thenReturn(Optional.of(existingPayment))  // Second call - found
            .thenReturn(Optional.of(existingPayment)); // Third call - found

        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenAnswer(invocation -> {
                DBPayment payment = invocation.getArgument(0);
                payment.setId(5L);
                return payment;
            });
        when(repo.findById(5L)).thenReturn(Optional.of(existingPayment));

        // When - three calls with same key
        PaymentResponse response1 = controller.pay(request, idempotencyKey);
        PaymentResponse response2 = controller.pay(request, idempotencyKey);
        PaymentResponse response3 = controller.pay(request, idempotencyKey);

        // Then - all return same ID
        assertEquals("5", response1.getId());
        assertEquals("5", response2.getId());
        assertEquals("5", response3.getId());
        
        // But save should only happen once
        verify(repo, times(1)).saveAndFlush(any(DBPayment.class));
    }

    @Test
    public void testDifferentKeys_DifferentPayments() {
        // Given
        String key1 = "key-001";
        String key2 = "key-002";

        when(repo.findByIdempotencyKey(key1)).thenReturn(Optional.empty());
        when(repo.findByIdempotencyKey(key2)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenAnswer(invocation -> {
                DBPayment payment = invocation.getArgument(0);
                if (payment.getIdempotencyKey().equals(key1)) {
                    payment.setId(1L);
                } else {
                    payment.setId(2L);
                }
                return payment;
            });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment p = new DBPayment();
            p.setId(1L);
            p.setNumber("encrypted");
            return Optional.of(p);
        });
        when(repo.findById(2L)).thenAnswer(invocation -> {
            DBPayment p = new DBPayment();
            p.setId(2L);
            p.setNumber("encrypted");
            return Optional.of(p);
        });

        // When
        PaymentResponse response1 = controller.pay(request, key1);
        PaymentResponse response2 = controller.pay(request, key2);

        // Then - different IDs
        assertEquals("1", response1.getId());
        assertEquals("2", response2.getId());
        
        // Two saves
        verify(repo, times(2)).saveAndFlush(any(DBPayment.class));
    }

    // ==================== IDEMPOTENCY KEY VALIDATION TESTS ====================

    @Test
    public void testWhitespaceOnlyKey_TreatedAsEmpty() {
        // Given - whitespace-only key should be treated as null
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(request, "   ");

        // Then - should be treated as no key
        assertNotNull(response);
        verify(repo, never()).findByIdempotencyKey(anyString());
    }

    @Test
    public void testKeyWithLeadingTrailingWhitespace_Trimmed() {
        // Given - key with whitespace
        String keyWithSpace = "  test-key-001  ";
        String trimmedKey = "test-key-001";
        
        when(repo.findByIdempotencyKey(trimmedKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(request, keyWithSpace);

        // Then - should use trimmed key
        assertNotNull(response);
        verify(repo).findByIdempotencyKey(trimmedKey);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testKeyExceedsMaxLength() {
        // Given - 65 character key (exceeds 64 limit)
        String longKey = new String(new char[65]).replace('\0', 'a');

        // When - should throw exception
        controller.pay(request, longKey);
    }

    @Test
    public void testKeyAtMaxLength() {
        // Given - exactly 64 character key
        String maxKey = new String(new char[64]).replace('\0', 'a');
        
        when(repo.findByIdempotencyKey(maxKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        PaymentResponse response = controller.pay(request, maxKey);

        // Then - should succeed
        assertNotNull(response);
        verify(repo).findByIdempotencyKey(maxKey);
    }

    // ==================== SPAN RESOURCE MANAGEMENT TESTS ====================

    @Test
    public void testSpanAlwaysFinished_OnSuccess() {
        // Given
        String idempotencyKey = "span-test";
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        controller.pay(request, idempotencyKey);

        // Then - span should be finished
        verify(span).finish();
    }

    @Test
    public void testSpanNotStarted_OnIdempotentHit() {
        // Given - early idempotent hit returns before span is created
        String idempotencyKey = "span-hit-test";
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber("encrypted");
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existing));

        // When
        controller.pay(request, idempotencyKey);

        // Then - span is NOT started/finished for early idempotent hits
        // because the span is created after the idempotency check
        verify(tracer, never()).buildSpan(anyString());
    }

    @Test
    public void testSpanAlwaysFinished_OnException() {
        // Given - exception during save
        String idempotencyKey = "span-exception-test";
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new RuntimeException("DB Error"));

        // When/Then - exception should be thrown but span should be finished
        try {
            controller.pay(request, idempotencyKey);
        } catch (RuntimeException e) {
            // Expected
        }

        // Span should still be finished even on exception
        verify(span).finish();
    }

    @Test
    public void testSpanAlwaysFinished_OnCollision() {
        // Given - collision scenario
        String idempotencyKey = "span-collision-test";
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber("encrypted");
        
        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new DataIntegrityViolationException("Duplicate"));

        // When
        controller.pay(request, idempotencyKey);

        // Then - span should be finished
        verify(span).finish();
    }

    // ==================== METRICS TESTS ====================

    @Test
    public void testMetrics_NewPaymentWithKey() {
        // Given
        String idempotencyKey = "metrics-test";
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        controller.pay(request, idempotencyKey);

        // Then - metric should be recorded
        assertEquals(1, meterRegistry.counter("payment.created", "idempotent", "true").count(), 0.01);
    }

    @Test
    public void testMetrics_NewPaymentWithoutKey() {
        // Given
        when(repo.saveAndFlush(any(DBPayment.class))).thenAnswer(invocation -> {
            DBPayment payment = invocation.getArgument(0);
            payment.setId(1L);
            return payment;
        });
        when(repo.findById(1L)).thenAnswer(invocation -> {
            DBPayment payment = new DBPayment();
            payment.setId(1L);
            payment.setNumber("encrypted");
            return Optional.of(payment);
        });

        // When
        controller.pay(request, null);

        // Then - metric should be recorded
        assertEquals(1, meterRegistry.counter("payment.created", "idempotent", "false").count(), 0.01);
    }

    @Test
    public void testMetrics_IdempotentHit() {
        // Given
        String idempotencyKey = "metrics-hit-test";
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber("encrypted");
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existing));

        // When
        controller.pay(request, idempotencyKey);

        // Then - metric should be recorded
        assertEquals(1, meterRegistry.counter("payment.idempotent", "result", "hit").count(), 0.01);
    }

    @Test
    public void testMetrics_Collision() {
        // Given
        String idempotencyKey = "metrics-collision-test";
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber("encrypted");
        
        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new DataIntegrityViolationException("Duplicate"));

        // When
        controller.pay(request, idempotencyKey);

        // Then - metric should be recorded
        assertEquals(1, meterRegistry.counter("payment.idempotent", "result", "collision").count(), 0.01);
    }

    // ==================== CONSISTENT RESPONSE DATA TESTS ====================

    @Test
    public void testIdempotentResponse_ReturnsConsistentData() {
        // Given
        String idempotencyKey = "consistent-data-test";
        String storedNumber = "stored-encrypted-number";
        
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber(storedNumber);
        when(repo.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existing));

        // When - send different card number
        request.setNumber("9999-9999-9999-9999");
        PaymentResponse response = controller.pay(request, idempotencyKey);

        // Then - both plaintext and ciphertext should be from stored payment
        assertEquals(storedNumber, response.getPlaintext());
        assertEquals(storedNumber, response.getCiphertext());
    }

    @Test
    public void testCollisionResponse_ReturnsConsistentData() {
        // Given
        String idempotencyKey = "consistent-collision-test";
        String storedNumber = "stored-encrypted-number";
        
        DBPayment existing = new DBPayment();
        existing.setId(1L);
        existing.setNumber(storedNumber);
        
        when(repo.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any(DBPayment.class)))
            .thenThrow(new DataIntegrityViolationException("Duplicate"));

        // When - send different card number
        request.setNumber("9999-9999-9999-9999");
        PaymentResponse response = controller.pay(request, idempotencyKey);

        // Then - both plaintext and ciphertext should be from stored payment
        assertEquals(storedNumber, response.getPlaintext());
        assertEquals(storedNumber, response.getCiphertext());
    }
}
