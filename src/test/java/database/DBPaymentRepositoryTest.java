package database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Optional;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import payments.Application;

@RunWith(SpringRunner.class)
@SpringBootTest(classes = Application.class)
@TestPropertySource(properties = {
    "app.storage=db",
    "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.cloud.vault.enabled=false"
})
public class DBPaymentRepositoryTest {

    @Autowired
    private DBPaymentRepository repository;

    private DBPayment createPayment(String key, String name, String number) {
        DBPayment payment = new DBPayment();
        payment.setIdempotencyKey(key);
        payment.setName(name);
        payment.setType("visa");
        payment.setNumber(number);
        payment.setExpiry("12/25");
        payment.setCvc("123");
        return payment;
    }

    @Test
    public void testSaveAndFindById() {
        // Given
        DBPayment payment = createPayment("repo-key-001", "Test User", "4111-1111-1111-1111");

        // When
        DBPayment saved = repository.saveAndFlush(payment);
        Optional<DBPayment> found = repository.findById(saved.getId());

        // Then
        assertTrue(found.isPresent());
        assertEquals("Test User", found.get().getName());
        assertEquals("repo-key-001", found.get().getIdempotencyKey());
    }

    @Test
    public void testFindByIdempotencyKey() {
        // Given
        String key = "repo-find-key";
        DBPayment payment = createPayment(key, "Find User", "4111-1111-1111-1111");
        repository.saveAndFlush(payment);

        // When
        Optional<DBPayment> found = repository.findByIdempotencyKey(key);

        // Then
        assertTrue(found.isPresent());
        assertEquals("Find User", found.get().getName());
        assertEquals(key, found.get().getIdempotencyKey());
    }

    @Test
    public void testFindByIdempotencyKey_NotFound() {
        // When
        Optional<DBPayment> found = repository.findByIdempotencyKey("non-existent-key");

        // Then
        assertFalse(found.isPresent());
    }

    @Test
    public void testIdempotencyKey_UniqueConstraint() {
        // Given
        String key = "unique-constraint-key";
        DBPayment payment1 = createPayment(key, "User 1", "4111-1111-1111-1111");
        DBPayment payment2 = createPayment(key, "User 2", "5555-5555-5555-5555");

        // When - save first
        repository.saveAndFlush(payment1);

        // Then - second should fail
        try {
            repository.saveAndFlush(payment2);
            throw new AssertionError("Should have thrown DataIntegrityViolationException");
        } catch (DataIntegrityViolationException e) {
            // Expected
        }
    }

    @Test
    public void testNullIdempotencyKey_Allowed() {
        // Given - no idempotency key
        DBPayment payment = new DBPayment();
        payment.setName("No Key User");
        payment.setType("mastercard");
        payment.setNumber("5555-5555-5555-5555");
        payment.setExpiry("12/25");
        payment.setCvc("123");

        // When
        DBPayment saved = repository.saveAndFlush(payment);

        // Then
        assertNotNull(saved.getId());
        assertEquals(null, saved.getIdempotencyKey());
    }

    @Test
    public void testMultipleNullIdempotencyKeys() {
        // Given - multiple payments without keys (should all succeed)
        DBPayment payment1 = new DBPayment();
        payment1.setName("User 1");
        payment1.setType("visa");
        payment1.setNumber("4111-1111-1111-1111");
        payment1.setExpiry("12/25");
        payment1.setCvc("123");
        payment1.setIdempotencyKey(null);

        DBPayment payment2 = new DBPayment();
        payment2.setName("User 2");
        payment2.setType("mastercard");
        payment2.setNumber("5555-5555-5555-5555");
        payment2.setExpiry("12/25");
        payment2.setCvc("123");
        payment2.setIdempotencyKey(null);

        // When
        DBPayment saved1 = repository.saveAndFlush(payment1);
        DBPayment saved2 = repository.saveAndFlush(payment2);

        // Then - both should have different IDs
        assertNotNull(saved1.getId());
        assertNotNull(saved2.getId());
        assertFalse(saved1.getId().equals(saved2.getId()));
    }

    @Test
    public void testFindByIdempotencyKey_NullSearch() {
        // Given - a payment without idempotency key
        DBPayment payment = new DBPayment();
        payment.setName("Test");
        payment.setType("visa");
        payment.setNumber("4111-1111-1111-1111");
        payment.setExpiry("12/25");
        payment.setCvc("123");
        payment.setIdempotencyKey(null);
        repository.saveAndFlush(payment);

        // When - search by null key
        // Note: Searching by null may return multiple results or behave unpredictably
        // depending on the JPA provider. This test verifies the method doesn't crash.
        try {
            Optional<DBPayment> found = repository.findByIdempotencyKey(null);
            // If we get here, either empty or a result was returned
            assertNotNull(found);
        } catch (Exception e) {
            // Some JPA providers throw exception for null query parameters
            // This is acceptable behavior
            assertTrue(e instanceof org.springframework.dao.IncorrectResultSizeDataAccessException ||
                      e.getCause() instanceof javax.persistence.NonUniqueResultException);
        }
    }

    @Test
    public void testUpdatePayment() {
        // Given
        DBPayment payment = createPayment("update-key", "Original", "4111-1111-1111-1111");
        DBPayment saved = repository.saveAndFlush(payment);
        Long id = saved.getId();

        // When - update
        saved.setName("Updated Name");
        repository.saveAndFlush(saved);

        // Then
        Optional<DBPayment> found = repository.findById(id);
        assertTrue(found.isPresent());
        assertEquals("Updated Name", found.get().getName());
    }

    @Test
    public void testDeletePayment() {
        // Given
        DBPayment payment = createPayment("delete-key", "To Delete", "4111-1111-1111-1111");
        DBPayment saved = repository.saveAndFlush(payment);
        Long id = saved.getId();

        // When
        repository.deleteById(id);

        // Then
        Optional<DBPayment> found = repository.findById(id);
        assertFalse(found.isPresent());
    }

    @Test
    public void testIdempotencyKey_MaxLength() {
        // Given - 64 character key
        String longKey = new String(new char[64]).replace('\0', 'a');
        DBPayment payment = createPayment(longKey, "Long Key User", "4111-1111-1111-1111");

        // When
        DBPayment saved = repository.saveAndFlush(payment);

        // Then
        assertNotNull(saved.getId());
        assertEquals(longKey, saved.getIdempotencyKey());
    }

    @Test(expected = Exception.class)
    public void testIdempotencyKey_TooLong() {
        // Given - 65 character key (exceeds limit)
        String tooLongKey = new String(new char[65]).replace('\0', 'a');
        DBPayment payment = createPayment(tooLongKey, "Too Long Key User", "4111-1111-1111-1111");

        // When - should fail
        repository.saveAndFlush(payment);
    }

    @Test
    public void testEntityFields() {
        // Given
        DBPayment payment = new DBPayment();
        payment.setIdempotencyKey("entity-test");
        payment.setName("Test");
        payment.setType("amex");
        payment.setNumber("3782-822463-10005");
        payment.setExpiry("06/27");
        payment.setCvc("1234");

        // When
        DBPayment saved = repository.saveAndFlush(payment);

        // Then
        assertEquals("entity-test", saved.getIdempotencyKey());
        assertEquals("Test", saved.getName());
        assertEquals("amex", saved.getType());
        assertEquals("3782-822463-10005", saved.getNumber());
        assertEquals("06/27", saved.getExpiry());
        assertEquals("1234", saved.getCvc());
    }

    @Test
    public void testToString() {
        // Given
        DBPayment payment = new DBPayment();
        payment.setIdempotencyKey("toString-test");
        payment.setName("ToString Test");
        payment.setType("visa");
        payment.setNumber("4111-1111-1111-1111");
        payment.setExpiry("12/25");
        payment.setCvc("123");

        // When
        String str = payment.toString();

        // Then
        assertNotNull(str);
        assertTrue(str.contains("ToString Test"));
        assertTrue(str.contains("4111-1111-1111-1111"));
    }
}
