package dev.njabulo.spaza.shop.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import dev.njabulo.spaza.shop.common.FrequencyType;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CheckoutRequest(
        @NotNull(message = INVALID_ID) @Positive(message = INVALID_ID) Long magazineId,
        @NotNull(message = INVALID_FREQUENCY) FrequencyType paymentFrequency,
        @NotBlank(message = INVALID_EMAIL) @Email(message = INVALID_EMAIL)
        @Size(max = 250, message = INVALID_EMAIL) String emailAddress,
        @Size(max = 150, message = INVALID_FIRST_NAME) String firstName,
        @Size(max = 150, message = INVALID_LAST_NAME) String lastName) {

    public static final String INVALID_ID = "Enter a positive integer for magazineId.";
    public static final String INVALID_FREQUENCY = "Choose MONTHLY or ANNUALLY.";
    public static final String INVALID_EMAIL = "Enter a valid email address of up to 250 characters.";
    public static final String INVALID_FIRST_NAME = "Enter a first name of up to 150 characters.";
    public static final String INVALID_LAST_NAME = "Enter a last name of up to 150 characters.";
}
