package database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DBPaymentTest {

    @Test
    public void testDefaultConstructor() {
        // When
        DBPayment payment = new DBPayment();

        // Then
        assertNull(payment.getId());
        assertNull(payment.getIdempotencyKey());
        assertNull(payment.getName());
        assertNull(payment.getType());
        assertNull(payment.getNumber());
        assertNull(payment.getExpiry());
        assertNull(payment.getCvc());
    }

    @Test
    public void testSettersAndGetters() {
        // Given
        DBPayment payment = new DBPayment();

        // When
        payment.setId(1L);
        payment.setIdempotencyKey("test-key");
        payment.setName("John Doe");
        payment.setType("visa");
        payment.setNumber("4111-1111-1111-1111");
        payment.setExpiry("12/25");
        payment.setCvc("123");

        // Then
        assertEquals(Long.valueOf(1L), payment.getId());
        assertEquals("test-key", payment.getIdempotencyKey());
        assertEquals("John Doe", payment.getName());
        assertEquals("visa", payment.getType());
        assertEquals("4111-1111-1111-1111", payment.getNumber());
        assertEquals("12/25", payment.getExpiry());
        assertEquals("123", payment.getCvc());
    }

    @Test
    public void testIdempotencyKey_Null() {
        // Given
        DBPayment payment = new DBPayment();

        // When
        payment.setIdempotencyKey(null);

        // Then
        assertNull(payment.getIdempotencyKey());
    }

    @Test
    public void testIdempotencyKey_EmptyString() {
        // Given
        DBPayment payment = new DBPayment();

        // When
        payment.setIdempotencyKey("");

        // Then
        assertEquals("", payment.getIdempotencyKey());
    }

    @Test
    public void testIdempotencyKey_MaxLength() {
        // Given
        DBPayment payment = new DBPayment();
        String longKey = new String(new char[64]).replace('\0', 'a');

        // When
        payment.setIdempotencyKey(longKey);

        // Then
        assertEquals(64, payment.getIdempotencyKey().length());
        assertEquals(longKey, payment.getIdempotencyKey());
    }

    @Test
    public void testToString_NotNull() {
        // Given
        DBPayment payment = new DBPayment();
        payment.setId(1L);
        payment.setName("Test");

        // When
        String result = payment.toString();

        // Then
        assertTrue(result != null);
        assertTrue(result.contains("DBPayment"));
    }

    @Test
    public void testToString_ContainsAllFields() {
        // Given
        DBPayment payment = new DBPayment();
        payment.setId(123L);
        payment.setIdempotencyKey("my-key");
        payment.setName("Test Name");
        payment.setType("mastercard");
        payment.setNumber("5555-5555-5555-5555");
        payment.setExpiry("06/27");
        payment.setCvc("456");

        // When
        String result = payment.toString();

        // Then
        assertTrue(result.contains("123"));
        assertTrue(result.contains("Test Name"));
        assertTrue(result.contains("mastercard"));
        assertTrue(result.contains("5555-5555-5555-5555"));
        assertTrue(result.contains("06/27"));
    }

    @Test
    public void testSetId_Null() {
        // Given
        DBPayment payment = new DBPayment();
        payment.setId(1L);

        // When
        payment.setId(null);

        // Then
        assertNull(payment.getId());
    }

    @Test
    public void testFieldIndependence() {
        // Given
        DBPayment payment1 = new DBPayment();
        payment1.setIdempotencyKey("key-1");
        payment1.setName("Name 1");

        DBPayment payment2 = new DBPayment();
        payment2.setIdempotencyKey("key-2");
        payment2.setName("Name 2");

        // Then - changing one should not affect the other
        assertEquals("key-1", payment1.getIdempotencyKey());
        assertEquals("Name 1", payment1.getName());
        assertEquals("key-2", payment2.getIdempotencyKey());
        assertEquals("Name 2", payment2.getName());
    }
}
