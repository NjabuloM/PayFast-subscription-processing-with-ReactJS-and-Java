package dev.njabulo.spaza.shop.web.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import dev.njabulo.spaza.shop.persistence.model.Magazine;
import dev.njabulo.spaza.shop.persistence.service.ShopService;
import dev.njabulo.spaza.shop.web.dto.CheckoutRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.Map;
import java.util.TreeMap;

@RestController
public class CheckoutController {
    private final ShopService shopService;

    public CheckoutController(ShopService shopService) {
        this.shopService = shopService;
    }

    @PostMapping("/shop/newsstand/checkout")
    public ResponseEntity<?> checkout(@Valid @RequestBody CheckoutRequest request) {
        Magazine magazine = shopService.getMagazineById(request.magazineId());
        if (magazine == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new CheckoutError(Map.of("magazineId", "Magazine not found.")));
        }
        return ResponseEntity.accepted().body(shopService.checkout(request, magazine));
    }

    // The existing React client displays Error. Other clients can use the per-field messages.
    record CheckoutError(@JsonProperty("Error") String message, Map<String, String> fieldErrors) {
        CheckoutError(Map<String, String> errors) {
            this(String.join(" ", errors.values()), errors);
        }
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    CheckoutError invalidFields(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new TreeMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage()));
        return new CheckoutError(errors);
    }

    // Jackson rejects unknown enum values and incompatible JSON types before Bean Validation runs.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    CheckoutError unreadableRequest(HttpMessageNotReadableException exception) {
        if (exception.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            String field = String.valueOf(mapping.getPath().get(0).getFieldName());
            String message = switch (field) {
                case "magazineId" -> CheckoutRequest.INVALID_ID;
                case "paymentFrequency" -> CheckoutRequest.INVALID_FREQUENCY;
                case "emailAddress" -> CheckoutRequest.INVALID_EMAIL;
                case "firstName" -> CheckoutRequest.INVALID_FIRST_NAME;
                case "lastName" -> CheckoutRequest.INVALID_LAST_NAME;
                default -> null;
            };
            if (message != null) {
                return new CheckoutError(Map.of(field, message));
            }
        }
        return new CheckoutError(Map.of("body", "Provide a valid JSON checkout object."));
    }
}
