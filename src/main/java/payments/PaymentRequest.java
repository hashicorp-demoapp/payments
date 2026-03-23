package payments;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

/**
 * Payment request DTO with validation constraints.
 */
class PaymentRequest {

	@NotBlank(message = "Name is required")
	private String name;
	
	@NotBlank(message = "Card type is required")
	@Pattern(regexp = "^(visa|mastercard|amex|discover)$", 
			message = "Card type must be one of: visa, mastercard, amex, discover")
	private String type;
	
	@NotBlank(message = "Card number is required")
	@Pattern(regexp = "^([0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{4}|[0-9]{4}-[0-9]{6}-[0-9]{5})$", 
			message = "Card number must be in format: XXXX-XXXX-XXXX-XXXX or XXXX-XXXXXX-XXXXX (Amex)")
	private String number;
	
	@NotBlank(message = "Expiry date is required")
	@Pattern(regexp = "^(0[1-9]|1[0-2])/\\d{2}$", 
			message = "Expiry must be in format: MM/YY")
	private String expiry;
	
	@NotBlank(message = "CVC is required")
	@Pattern(regexp = "^\\d{3,4}$", 
			message = "CVC must be 3 or 4 digits")
	private String cvc;

	public String getName() {
		return name;
	}

	public String getType() {
		return type;
	}

	public String getNumber() {
		return number;
	}

	public String getExpiry() {
		return expiry;
	}

	public String getCvc() {
		return cvc;
	}

	public void setName(String name) {
		this.name = name;
	}

	public void setType(String type) {
		this.type = type;
	}

	public void setNumber(String number) {
		this.number = number;
	}

	public void setExpiry(String exp) {
		this.expiry = exp;
	}

	public void setCvc(String cvc) {
		this.cvc = cvc;
	}
}
