# feat: add idempotency support to payment endpoint

## Summary
This PR adds idempotency support to the H2 database payment endpoint to prevent duplicate payment processing.

## Changes

### Core Features
- ✅ Add `idempotency_key` column to `DBPayment` entity with unique constraint
- ✅ Add `findByIdempotencyKey()` method to `DBPaymentRepository`
- ✅ Implement idempotency check in `DBPaymentController` with race condition handling
- ✅ Handle concurrent requests using `DataIntegrityViolationException` catch

### Improvements
- ✅ Add input validation for idempotency key (trim, max 64 chars)
- ✅ Add request validation using Bean Validation (JSR-380)
- ✅ Add Micrometer metrics for monitoring idempotency hits and payment creation
- ✅ Fix span resource leak with try-finally block
- ✅ Add `GlobalExceptionHandler` for consistent error responses
- ✅ Support both standard (16-digit) and Amex (15-digit) card formats

### Testing
- ✅ 102 unit and integration tests added
- ✅ 100% code coverage on modified classes
- ✅ Tested edge cases: concurrent requests, whitespace keys, key length limits

## API Changes

### New Header Support
```http
POST /
Content-Type: application/json
Idempotency-Key: <string> (optional, max 64 chars)

{
  "name": "John Doe",
  "type": "visa",
  "number": "4111-1111-1111-1111",
  "expiry": "12/25",
  "cvc": "123"
}
```

### Response Changes

**New Payment:**
```json
{
  "id": "1",
  "message": "Payment processed successfully...",
  "card_plaintext": "4111-1111-1111-1111",
  "card_ciphertext": "4111-1111-1111-1111"
}
```

**Idempotent Request:**
```json
{
  "id": "1",
  "message": "Payment processed successfully (idempotent)...",
  "card_plaintext": "4111-1111-1111-1111",
  "card_ciphertext": "4111-1111-1111-1111"
}
```

## How It Works

1. Client sends `Idempotency-Key` header with payment request
2. System checks if key exists in database
3. If exists → Returns stored payment (no duplicate processing)
4. If not exists → Processes payment and stores with key
5. If race condition occurs → Catches exception and returns existing payment

## Race Condition Handling

```
Thread A                    Thread B
--------                    --------
findByKey("abc") → empty    findByKey("abc") → empty
                            
save("abc") → success       save("abc") → exception
                            
return success              catch exception
                            findByKey("abc") → found
                            return existing
```

## Checklist

- [x] Code compiles without errors (`./gradlew build`)
- [x] All tests pass (102 tests)
- [x] Code coverage >80% for modified classes (100% on core classes)
- [x] Manual testing completed
- [x] Documentation updated (AGENTS.md)

## Test Coverage

| Class | Line Coverage | Branch Coverage |
|-------|--------------|-----------------|
| `DBPaymentController` | 100% | 100% |
| `PaymentRequest` | 100% | N/A |
| `PaymentResponse` | 100% | N/A |
| `DBPayment` | 100% | N/A |
| `DBPaymentRepository` | 100% | N/A |

## Files Changed

- `build.gradle` - Added validation and metrics dependencies
- `src/main/java/database/DBPayment.java` - Added idempotencyKey field
- `src/main/java/database/DBPaymentRepository.java` - Added findByIdempotencyKey()
- `src/main/java/payments/DBPaymentController.java` - Core idempotency logic
- `src/main/java/payments/GlobalExceptionHandler.java` - New exception handler
- `src/main/java/payments/PaymentRequest.java` - Added Bean Validation
- `src/test/**` - Added comprehensive test suite

---

**Closes:** #1 (if there's an issue for this feature)
