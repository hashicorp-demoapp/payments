package payments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "app.storage=db",
    "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
    "spring.datasource.username=sa",
    "spring.datasource.password=password",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.cloud.vault.enabled=false"
})
@ActiveProfiles("test")
public class DBPaymentControllerIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    private PaymentRequest createRequest(String name, String type, String number, String expiry, String cvc) {
        PaymentRequest request = new PaymentRequest();
        request.setName(name);
        request.setType(type);
        request.setNumber(number);
        request.setExpiry(expiry);
        request.setCvc(cvc);
        return request;
    }

    private PaymentRequest createValidRequest() {
        return createRequest("John Doe", "visa", "4111-1111-1111-1111", "12/25", "123");
    }

    private HttpEntity<PaymentRequest> createRequestEntity(PaymentRequest request, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return new HttpEntity<>(request, headers);
    }

    // ==================== NEW PAYMENT TESTS ====================

    @Test
    public void testCreateNewPayment_WithIdempotencyKey() {
        // Given
        PaymentRequest request = createValidRequest();
        HttpEntity<PaymentRequest> entity = createRequestEntity(request, "int-test-key-001");

        // When
        ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);

        // Then
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getId());
        assertTrue(response.getBody().getMessage().contains("successfully"));
    }

    @Test
    public void testCreateNewPayment_WithoutIdempotencyKey() {
        // Given
        PaymentRequest request = createValidRequest();
        HttpEntity<PaymentRequest> entity = createRequestEntity(request, null);

        // When
        ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);

        // Then
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getId());
    }

    // ==================== DUPLICATE PAYMENT TESTS ====================

    @Test
    public void testDuplicatePayment_ReturnsSameId() {
        // Given
        String idempotencyKey = "int-test-duplicate-001";
        PaymentRequest request1 = createValidRequest();
        PaymentRequest request2 = createRequest("Different User", "mastercard", 
                "5555-5555-5555-5555", "06/26", "456");

        // When - first request
        ResponseEntity<PaymentResponse> response1 = restTemplate.postForEntity(
                "/", createRequestEntity(request1, idempotencyKey), PaymentResponse.class);

        // Then - first request succeeds
        assertEquals(HttpStatus.OK, response1.getStatusCode());
        assertNotNull(response1.getBody());
        String firstId = response1.getBody().getId();

        // When - duplicate request with different body data
        ResponseEntity<PaymentResponse> response2 = restTemplate.postForEntity(
                "/", createRequestEntity(request2, idempotencyKey), PaymentResponse.class);

        // Then - returns same ID (idempotent)
        assertEquals(HttpStatus.OK, response2.getStatusCode());
        assertNotNull(response2.getBody());
        assertEquals(firstId, response2.getBody().getId());
        assertTrue(response2.getBody().getMessage().contains("idempotent"));
    }

    @Test
    public void testDuplicatePayment_ReturnsConsistentData() {
        // Given
        String idempotencyKey = "int-test-consistent-001";
        PaymentRequest request = createValidRequest();

        // When - first request
        ResponseEntity<PaymentResponse> response1 = restTemplate.postForEntity(
                "/", createRequestEntity(request, idempotencyKey), PaymentResponse.class);

        // Then
        assertEquals(HttpStatus.OK, response1.getStatusCode());
        assertNotNull(response1.getBody());
        String id1 = response1.getBody().getId();
        String ciphertext1 = response1.getBody().getCiphertext();

        // When - duplicate with different card number
        PaymentRequest duplicateRequest = createRequest("Different", "mastercard", 
                "5555-5555-5555-5555", "06/26", "456");
        ResponseEntity<PaymentResponse> response2 = restTemplate.postForEntity(
                "/", createRequestEntity(duplicateRequest, idempotencyKey), PaymentResponse.class);

        // Then - should return same ID (idempotent)
        assertEquals(HttpStatus.OK, response2.getStatusCode());
        assertNotNull(response2.getBody());
        assertEquals(id1, response2.getBody().getId());
        // Both plaintext and ciphertext should be consistent (from stored data)
        assertEquals(ciphertext1, response2.getBody().getCiphertext());
        assertEquals(ciphertext1, response2.getBody().getPlaintext());
    }

    // ==================== CONCURRENT REQUEST TESTS ====================

    @Test
    public void testConcurrentRequests_SameIdempotencyKey() throws InterruptedException {
        // Given
        String idempotencyKey = "concurrent-key-001";
        PaymentRequest request = createValidRequest();
        int threadCount = 10;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch completeLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        
        AtomicReference<String> successfulId = new AtomicReference<>();
        AtomicInteger successCount = new AtomicInteger(0);

        // When - fire multiple concurrent requests
        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await(); // Wait for signal to start
                    ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                            "/", createRequestEntity(request, idempotencyKey), PaymentResponse.class);
                    
                    if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                        successfulId.set(response.getBody().getId());
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    System.err.println("Error: " + e.getMessage());
                } finally {
                    completeLatch.countDown();
                }
            });
        }

        // Start all threads at once
        startLatch.countDown();
        
        // Wait for all to complete
        boolean completed = completeLatch.await(30, TimeUnit.SECONDS);
        executor.shutdown();
        
        assertTrue("All threads should complete", completed);
        assertEquals("All requests should succeed", threadCount, successCount.get());
        assertNotNull("Should have a successful ID", successfulId.get());
    }

    @Test
    public void testConcurrentRequests_DifferentIdempotencyKeys() throws InterruptedException {
        // Given
        int threadCount = 5;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch completeLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        
        AtomicInteger successCount = new AtomicInteger(0);

        // When - fire concurrent requests with different keys
        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    PaymentRequest request = createRequest("User" + index, "visa", 
                            String.format("4111-1111-1111-11%02d", index), "12/25", "123");
                    String key = "unique-key-" + index;
                    
                    ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                            "/", createRequestEntity(request, key), PaymentResponse.class);
                    
                    if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    System.err.println("Error: " + e.getMessage());
                } finally {
                    completeLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean completed = completeLatch.await(30, TimeUnit.SECONDS);
        executor.shutdown();
        
        assertTrue("All threads should complete", completed);
        assertEquals("All requests should succeed", threadCount, successCount.get());
    }

    // ==================== EDGE CASE TESTS ====================

    @Test
    public void testEmptyIdempotencyKey() {
        // Given - empty string should be treated as no key
        PaymentRequest request = createValidRequest();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", "");
        HttpEntity<PaymentRequest> entity = new HttpEntity<>(request, headers);

        // When
        ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);

        // Then - should create new payment (not check for existing)
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    public void testWhitespaceOnlyIdempotencyKey() {
        // Given - whitespace-only key should be treated as no key
        PaymentRequest request = createValidRequest();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", "   ");
        HttpEntity<PaymentRequest> entity = new HttpEntity<>(request, headers);

        // When
        ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);

        // Then - should create new payment
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    public void testIdempotencyKeyWithLeadingTrailingWhitespace() {
        // Given - key with whitespace that should be trimmed
        String keyWithSpace = "  test-key-trim  ";
        String trimmedKey = "test-key-trim";
        PaymentRequest request = createValidRequest();

        // When - first request with spaced key
        ResponseEntity<PaymentResponse> response1 = restTemplate.postForEntity(
                "/", createRequestEntity(request, keyWithSpace), PaymentResponse.class);

        assertEquals(HttpStatus.OK, response1.getStatusCode());
        String id1 = response1.getBody().getId();

        // When - second request with trimmed key
        ResponseEntity<PaymentResponse> response2 = restTemplate.postForEntity(
                "/", createRequestEntity(request, trimmedKey), PaymentResponse.class);

        // Then - should return same ID (whitespace was trimmed)
        assertEquals(HttpStatus.OK, response2.getStatusCode());
        assertEquals(id1, response2.getBody().getId());
        assertTrue(response2.getBody().getMessage().contains("idempotent"));
    }

    @Test
    public void testIdempotencyKey_MaxLength() {
        // Given - 64 character key (max length)
        String longKey = new String(new char[64]).replace('\0', 'a');
        assertEquals(64, longKey.length());
        
        PaymentRequest request = createValidRequest();
        HttpEntity<PaymentRequest> entity = createRequestEntity(request, longKey);

        // When
        ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);

        // Then
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        
        // Duplicate should work
        ResponseEntity<PaymentResponse> response2 = restTemplate.postForEntity(
                "/", entity, PaymentResponse.class);
        assertEquals(HttpStatus.OK, response2.getStatusCode());
        assertEquals(response.getBody().getId(), response2.getBody().getId());
    }

    @Test
    public void testIdempotencyKey_ExceedsMaxLength() {
        // Given - 65 character key (exceeds max)
        String tooLongKey = new String(new char[65]).replace('\0', 'a');
        assertEquals(65, tooLongKey.length());
        
        PaymentRequest request = createValidRequest();
        HttpEntity<PaymentRequest> entity = createRequestEntity(request, tooLongKey);

        // When
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", entity, String.class);

        // Then - should fail with 400 Bad Request
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testMixedRequests_WithAndWithoutKeys() {
        // Given - mix of requests with and without keys
        PaymentRequest request1 = createValidRequest();
        PaymentRequest request2 = createRequest("User2", "mastercard", 
                "5555-5555-5555-5555", "06/26", "456");
        PaymentRequest request3 = createRequest("User3", "amex", 
                "3782-822463-10005", "03/27", "789");

        // When
        ResponseEntity<PaymentResponse> response1 = restTemplate.postForEntity(
                "/", createRequestEntity(request1, "mixed-key-001"), PaymentResponse.class);
        ResponseEntity<PaymentResponse> response2 = restTemplate.postForEntity(
                "/", createRequestEntity(request2, null), PaymentResponse.class);
        ResponseEntity<PaymentResponse> response3 = restTemplate.postForEntity(
                "/", createRequestEntity(request3, "mixed-key-002"), PaymentResponse.class);

        // Then - all should succeed
        assertEquals(HttpStatus.OK, response1.getStatusCode());
        assertEquals(HttpStatus.OK, response2.getStatusCode());
        assertEquals(HttpStatus.OK, response3.getStatusCode());
        
        // All should have different IDs
        String id1 = response1.getBody().getId();
        String id2 = response2.getBody().getId();
        String id3 = response3.getBody().getId();
        
        assertTrue(!id1.equals(id2));
        assertTrue(!id2.equals(id3));
    }

    @Test
    public void testRapidFire_SameKey() throws InterruptedException {
        // Given
        String idempotencyKey = "rapid-fire-key";
        PaymentRequest request = createValidRequest();
        
        // When - rapid sequential requests
        String firstId = null;
        for (int i = 0; i < 20; i++) {
            ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                    "/", createRequestEntity(request, idempotencyKey), PaymentResponse.class);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            
            if (firstId == null) {
                firstId = response.getBody().getId();
            } else {
                assertEquals("All should return same ID", firstId, response.getBody().getId());
            }
        }
    }

    // ==================== REQUEST VALIDATION TESTS ====================

    @Test
    public void testInvalidRequest_MissingName() {
        PaymentRequest request = createRequest(null, "visa", 
                "4111-1111-1111-1111", "12/25", "123");
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testInvalidRequest_InvalidCardType() {
        PaymentRequest request = createRequest("John", "invalid_type", 
                "4111-1111-1111-1111", "12/25", "123");
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testInvalidRequest_InvalidCardNumberFormat() {
        PaymentRequest request = createRequest("John", "visa", 
                "4111111111111111", "12/25", "123");  // No dashes
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testInvalidRequest_InvalidExpiryFormat() {
        PaymentRequest request = createRequest("John", "visa", 
                "4111-1111-1111-1111", "2025-12", "123");  // Wrong format
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testInvalidRequest_InvalidExpiryMonth() {
        PaymentRequest request = createRequest("John", "visa", 
                "4111-1111-1111-1111", "13/25", "123");  // Invalid month
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testInvalidRequest_InvalidCvc() {
        PaymentRequest request = createRequest("John", "visa", 
                "4111-1111-1111-1111", "12/25", "12");  // Too short
        
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/", createRequestEntity(request, null), String.class);
        
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void testValidRequest_AllCardTypes() {
        // Test all valid card types (note: amex is 15 digits: 4-6-5 format)
        String[][] validCards = {
            {"visa", "4111-1111-1111-1111", "123"},
            {"mastercard", "5555-5555-5555-5555", "456"},
            {"amex", "3782-822463-10005", "7890"},  // 15 digits: 4-6-5
            {"discover", "6011-1111-1111-1117", "321"}
        };

        for (String[] card : validCards) {
            PaymentRequest request = createRequest("Test User", card[0], card[1], "12/25", card[2]);
            
            ResponseEntity<PaymentResponse> response = restTemplate.postForEntity(
                    "/", createRequestEntity(request, null), PaymentResponse.class);
            
            assertEquals("Card type " + card[0] + " should be valid", 
                    HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
        }
    }
}
