package payments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

public class PaymentResponseTest {

    @Test
    public void testConstructor() {
        PaymentResponse response = new PaymentResponse(
                "123",
                "Success",
                "4111-1111-1111-1111",
                "encrypted-card"
        );
        
        assertNotNull(response);
        assertEquals("123", response.getId());
        assertEquals("Success", response.getMessage());
        assertEquals("4111-1111-1111-1111", response.getPlaintext());
        assertEquals("encrypted-card", response.getCiphertext());
    }

    @Test
    public void testGetters() {
        PaymentResponse response = new PaymentResponse(
                "payment-456",
                "Payment processed",
                "5555-5555-5555-5555",
                "vault:v1:abc123"
        );
        
        assertEquals("payment-456", response.getId());
        assertEquals("Payment processed", response.getMessage());
        assertEquals("5555-5555-5555-5555", response.getPlaintext());
        assertEquals("vault:v1:abc123", response.getCiphertext());
    }

    @Test
    public void testIdempotencyMessage() {
        PaymentResponse response = new PaymentResponse(
                "789",
                "Payment processed successfully (idempotent)",
                "3782-822463-10005",
                "encrypted-amex"
        );
        
        assertEquals("789", response.getId());
        assertEquals("Payment processed successfully (idempotent)", response.getMessage());
        assertEquals("3782-822463-10005", response.getPlaintext());
        assertEquals("encrypted-amex", response.getCiphertext());
    }

    @Test
    public void testNullValues() {
        PaymentResponse response = new PaymentResponse(null, null, null, null);
        
        assertEquals(null, response.getId());
        assertEquals(null, response.getMessage());
        assertEquals(null, response.getPlaintext());
        assertEquals(null, response.getCiphertext());
    }

    @Test
    public void testEmptyStrings() {
        PaymentResponse response = new PaymentResponse("", "", "", "");
        
        assertEquals("", response.getId());
        assertEquals("", response.getMessage());
        assertEquals("", response.getPlaintext());
        assertEquals("", response.getCiphertext());
    }

    @Test
    public void testLongValues() {
        String longMessage = new String(new char[200]).replace('\0', 'a');
        String longId = "uuid-" + new String(new char[100]).replace('\0', 'b');
        
        PaymentResponse response = new PaymentResponse(
                longId,
                longMessage,
                "4111-1111-1111-1111",
                "vault:v1:" + new String(new char[500]).replace('\0', 'c')
        );
        
        assertEquals(longId, response.getId());
        assertEquals(longMessage, response.getMessage());
    }
}
