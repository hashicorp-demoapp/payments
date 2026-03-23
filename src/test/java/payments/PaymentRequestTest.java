package payments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;

import org.junit.BeforeClass;
import org.junit.Test;

public class PaymentRequestTest {

    private static Validator validator;

    @BeforeClass
    public static void setUpClass() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    public void testDefaultConstructor() {
        PaymentRequest request = new PaymentRequest();
        assertNull(request.getName());
        assertNull(request.getType());
        assertNull(request.getNumber());
        assertNull(request.getExpiry());
        assertNull(request.getCvc());
    }

    @Test
    public void testSettersAndGetters() {
        PaymentRequest request = new PaymentRequest();
        
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");
        
        assertEquals("John Doe", request.getName());
        assertEquals("visa", request.getType());
        assertEquals("4111-1111-1111-1111", request.getNumber());
        assertEquals("12/25", request.getExpiry());
        assertEquals("123", request.getCvc());
    }

    @Test
    public void testNullValues() {
        PaymentRequest request = new PaymentRequest();
        
        request.setName(null);
        request.setType(null);
        request.setNumber(null);
        request.setExpiry(null);
        request.setCvc(null);
        
        assertNull(request.getName());
        assertNull(request.getType());
        assertNull(request.getNumber());
        assertNull(request.getExpiry());
        assertNull(request.getCvc());
    }

    @Test
    public void testEmptyStrings() {
        PaymentRequest request = new PaymentRequest();
        
        request.setName("");
        request.setType("");
        request.setNumber("");
        request.setExpiry("");
        request.setCvc("");
        
        assertEquals("", request.getName());
        assertEquals("", request.getType());
        assertEquals("", request.getNumber());
        assertEquals("", request.getExpiry());
        assertEquals("", request.getCvc());
    }

    @Test
    public void testRealWorldValues() {
        PaymentRequest request = new PaymentRequest();
        
        request.setName("Gerard O'Connor");
        request.setType("mastercard");
        request.setNumber("5555-1234-5678-9012");
        request.setExpiry("06/27");
        request.setCvc("456");
        
        assertEquals("Gerard O'Connor", request.getName());
        assertEquals("mastercard", request.getType());
        assertEquals("5555-1234-5678-9012", request.getNumber());
        assertEquals("06/27", request.getExpiry());
        assertEquals("456", request.getCvc());
    }

    // ==================== VALIDATION TESTS ====================

    @Test
    public void testValidRequest() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertTrue("Valid request should have no violations", violations.isEmpty());
    }

    @Test
    public void testValidation_NullName() {
        PaymentRequest request = new PaymentRequest();
        request.setName(null);
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
        assertTrue(violations.iterator().next().getMessage().contains("Name"));
    }

    @Test
    public void testValidation_EmptyName() {
        PaymentRequest request = new PaymentRequest();
        request.setName("");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_NullType() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType(null);
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidType() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("invalid_card");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
        assertTrue(violations.iterator().next().getMessage().contains("Card type"));
    }

    @Test
    public void testValidation_ValidTypes() {
        String[] validTypes = {"visa", "mastercard", "amex", "discover"};
        
        for (String type : validTypes) {
            PaymentRequest request = new PaymentRequest();
            request.setName("John Doe");
            request.setType(type);
            request.setNumber("4111-1111-1111-1111");
            request.setExpiry("12/25");
            request.setCvc("123");

            Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
            assertTrue("Type " + type + " should be valid", violations.isEmpty());
        }
    }

    @Test
    public void testValidation_NullNumber() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber(null);
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidNumberFormat() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111111111111111");  // No dashes
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
        assertTrue(violations.iterator().next().getMessage().contains("Card number"));
    }

    @Test
    public void testValidation_ValidAmexFormat() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("amex");
        request.setNumber("3782-822463-10005");  // Amex 4-6-5 format
        request.setExpiry("12/25");
        request.setCvc("1234");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertTrue("Amex format should be valid", violations.isEmpty());
    }

    @Test
    public void testValidation_InvalidNumberTooShort() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111");  // Missing last group
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidNumberWithLetters() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-abcd");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_ValidNumberFormat() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("1234-5678-9012-3456");
        request.setExpiry("12/25");
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertTrue(violations.isEmpty());
    }

    @Test
    public void testValidation_NullExpiry() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry(null);
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidExpiryFormat() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("2025-12");  // Wrong format
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
        assertTrue(violations.iterator().next().getMessage().contains("Expiry"));
    }

    @Test
    public void testValidation_InvalidExpiryMonth() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("13/25");  // Invalid month
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidExpiryMonthZero() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("00/25");  // Invalid month
        request.setCvc("123");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_ValidExpiryFormats() {
        String[] validExpiries = {"01/25", "06/27", "12/30"};
        
        for (String expiry : validExpiries) {
            PaymentRequest request = new PaymentRequest();
            request.setName("John Doe");
            request.setType("visa");
            request.setNumber("4111-1111-1111-1111");
            request.setExpiry(expiry);
            request.setCvc("123");

            Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
            assertTrue("Expiry " + expiry + " should be valid", violations.isEmpty());
        }
    }

    @Test
    public void testValidation_NullCvc() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc(null);

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidCvcTooShort() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("12");  // Only 2 digits

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidCvcTooLong() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("12345");  // 5 digits

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_InvalidCvcWithLetters() {
        PaymentRequest request = new PaymentRequest();
        request.setName("John Doe");
        request.setType("visa");
        request.setNumber("4111-1111-1111-1111");
        request.setExpiry("12/25");
        request.setCvc("12a");

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertEquals(1, violations.size());
    }

    @Test
    public void testValidation_ValidCvcFormats() {
        String[] validCvcs = {"123", "456", "7890"};  // 3 or 4 digits
        
        for (String cvc : validCvcs) {
            PaymentRequest request = new PaymentRequest();
            request.setName("John Doe");
            request.setType("visa");
            request.setNumber("4111-1111-1111-1111");
            request.setExpiry("12/25");
            request.setCvc(cvc);

            Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
            assertTrue("CVC " + cvc + " should be valid", violations.isEmpty());
        }
    }

    @Test
    public void testValidation_MultipleViolations() {
        PaymentRequest request = new PaymentRequest();
        request.setName("");  // Empty
        request.setType("invalid");  // Invalid type
        request.setNumber("invalid");  // Invalid format
        request.setExpiry("invalid");  // Invalid format
        request.setCvc("invalid");  // Invalid format

        Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(request);
        assertTrue("Should have multiple violations", violations.size() > 1);
    }
}
