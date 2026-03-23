package payments;

import java.util.HashMap;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.dao.DataIntegrityViolationException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import database.DBPayment;
import database.DBPaymentRepository;
import io.opentracing.Span;
import io.opentracing.Tracer;

@RestController
@Component
@EntityScan("database")
@EnableJpaRepositories("database")
@ComponentScan(basePackages = "database")
@ConditionalOnProperty(value = "app.storage", havingValue = "db", matchIfMissing = false)
public class DBPaymentController {

	Logger logger = LoggerFactory.getLogger(DBPaymentController.class);
	
	@Autowired
	Tracer tracer;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	DBPaymentRepository repo;

	@Autowired
	private MeterRegistry meterRegistry;

	private static final int IDEMPOTENCY_KEY_MAX_LENGTH = 64;

	@PostMapping("/")
	@ResponseBody
	public PaymentResponse pay(@Valid @RequestBody PaymentRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

		// Normalize and validate idempotency key
		idempotencyKey = validateAndNormalizeIdempotencyKey(idempotencyKey);

		// Check for idempotency
		if (idempotencyKey != null) {
			logger.debug("Processing payment with idempotency key: {}", idempotencyKey);
			Optional<DBPayment> existing = repo.findByIdempotencyKey(idempotencyKey);
			if (existing.isPresent()) {
				logger.info("Idempotency key found, returning existing payment {}", existing.get().getId());
				// Record metric for idempotency hit
				Counter.builder("payment.idempotent")
					.tag("result", "hit")
					.register(meterRegistry)
					.increment();
				DBPayment dbPayment = existing.get();
				// Return consistent data from stored payment
				return new PaymentResponse(dbPayment.getId().toString(),
						"Payment processed successfully (idempotent), card details returned for demo purposes, not for production",
						dbPayment.getNumber(), dbPayment.getNumber());
			}
		} else {
			logger.debug("Processing payment without idempotency key");
		}

		// Log it - stdout
		logger.info("New payment");
		logger.info("Fullname: {}", request.getName());
		logger.info("CC Type: {}", request.getType());
		logger.info("CC Number: {}", request.getNumber());
		logger.info("CC Expiration: {}", request.getExpiry());
		logger.info("CC CVC: {}", request.getCvc());

		// Log it - trace
		Span cardSpan = tracer.buildSpan("process card").start();
		
		try {
			// Put the payment in the DB
			DBPayment dbPayment = new DBPayment();
			dbPayment.setIdempotencyKey(idempotencyKey);
			dbPayment.setName(request.getName());
			dbPayment.setType(request.getType());
			dbPayment.setNumber(request.getNumber());
			dbPayment.setExpiry(request.getExpiry());
			dbPayment.setCvc(request.getCvc());
			
			try {
				repo.saveAndFlush(dbPayment);
			} catch (DataIntegrityViolationException e) {
				// Race condition: another thread saved with same idempotency key
				logger.warn("Idempotency key collision detected for key: {}", idempotencyKey);
				Counter.builder("payment.idempotent")
					.tag("result", "collision")
					.register(meterRegistry)
					.increment();
				Optional<DBPayment> existing = repo.findByIdempotencyKey(idempotencyKey);
				if (existing.isPresent()) {
					logger.info("Returning existing payment {} after collision", existing.get().getId());
					DBPayment existingPayment = existing.get();
					// Return consistent data from stored payment
					return new PaymentResponse(existingPayment.getId().toString(),
							"Payment processed successfully (idempotent), card details returned for demo purposes, not for production",
							existingPayment.getNumber(), existingPayment.getNumber());
				}
				// Should not happen if constraint is properly configured, but rethrow if it does
				throw e;
			}
			
			// entityManager.clear() is needed to force re-read from DB 
			// so that Vault Transform encryption is applied to the returned value
			entityManager.clear();
			
			// Fetch the encrypted value from DB
			String ccCipher = repo.findById(dbPayment.getId())
					.map(DBPayment::getNumber)
					.orElse("unknown");
			
			HashMap<String, String> cardSpanMap = new HashMap<>();
			cardSpanMap.put("name", request.getName());
			cardSpanMap.put("type", request.getType());
			cardSpanMap.put("number", ccCipher);
			cardSpanMap.put("exp", request.getExpiry());
			cardSpan.log(cardSpanMap);

			// Record metric for new payment
			Counter.builder("payment.created")
				.tag("idempotent", idempotencyKey != null ? "true" : "false")
				.register(meterRegistry)
				.increment();

			return new PaymentResponse(dbPayment.getId().toString(),
					"Payment processed successfully, card details returned for demo purposes, not for production",
					request.getNumber(), ccCipher);
		} finally {
			// Always finish the span to prevent resource leak
			cardSpan.finish();
		}
	}

	/**
	 * Validates and normalizes the idempotency key.
	 * 
	 * @param key the raw idempotency key from header
	 * @return normalized key or null if invalid/empty
	 * @throws IllegalArgumentException if key exceeds max length
	 */
	private String validateAndNormalizeIdempotencyKey(String key) {
		if (key == null) {
			return null;
		}
		
		key = key.trim();
		
		if (key.isEmpty()) {
			return null;
		}
		
		if (key.length() > IDEMPOTENCY_KEY_MAX_LENGTH) {
			logger.warn("Idempotency-Key exceeds max length ({}): {}...", 
					IDEMPOTENCY_KEY_MAX_LENGTH, key.substring(0, 10));
			throw new IllegalArgumentException(
					"Idempotency-Key must not exceed " + IDEMPOTENCY_KEY_MAX_LENGTH + " characters");
		}
		
		return key;
	}

}