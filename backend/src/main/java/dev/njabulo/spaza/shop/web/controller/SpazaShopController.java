package dev.njabulo.spaza.shop.web.controller;

import dev.njabulo.spaza.shop.common.SubscriptionPlan;
import dev.njabulo.spaza.shop.persistence.model.Magazine;
import dev.njabulo.spaza.shop.persistence.service.ShopService;

import org.payment.gateway.PayFastProviderUtility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/shop")
public class SpazaShopController {
    Logger logger = LoggerFactory.getLogger(SpazaShopController.class);

    private final ShopService shopService;

    public SpazaShopController(ShopService shopService) {
        this.shopService = shopService;
    }

    @GetMapping("/newsstand")
    public List<Magazine> getNewsStand() {
        return shopService.viewMagazineStand();
    }

    @GetMapping("/newsstand/magazine/{id}")
    public Magazine getMagazine(@PathVariable long id) {
        return shopService.getMagazineById(id);
    }

    /** The billing options for a magazine, with prices worked out on the server */
    @GetMapping("/newsstand/magazine/{id}/plans")
    public ResponseEntity<List<SubscriptionPlan>> getPlans(@PathVariable long id) {
        Magazine magazine = shopService.getMagazineById(id);
        if (magazine == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(shopService.getPlans(magazine));
    }

    /**
     * PayFast's ITN (Instant Transaction Notification) endpoint, i.e. the NOTIFY_URL. PayFast calls it after the
     * first payment, after every recurring payment, and when the subscription is cancelled.
     */
    @PostMapping(value = "/payment/notification", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Object> payFastNotifyCallback(HttpServletRequest request) throws IOException {
        Map<String, String> receivedFields = readItnFields(request);

        boolean genuine = shopService.processPaymentNotification(receivedFields, request.getRemoteAddr());

        //A 200 tells PayFast the notification was received, so it won't be sent again. Rejected (e.g. forged)
        //notifications get a 400.
        return genuine ? ResponseEntity.ok().build() : ResponseEntity.badRequest().build();
    }

    /**
     * The ITN signature is computed over the fields in the order PayFast sent them. The Servlet API doesn't promise
     * to keep request parameters in that order, so the raw body is parsed instead. This only works while nothing
     * has read the request parameters yet (which would consume the body); if something has, fall back to them.
     */
    private Map<String, String> readItnFields(HttpServletRequest request) throws IOException {
        String body = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!body.isBlank()) {
            return PayFastProviderUtility.parseItnBody(body);
        }

        Map<String, String> fromParameters = new LinkedHashMap<>();
        request.getParameterMap().forEach((key, values) -> fromParameters.put(key, values.length > 0 ? values[0] : ""));
        if (!fromParameters.isEmpty()) {
            logger.warn("ITN body was already consumed; falling back to request parameters, whose order is not guaranteed");
        }
        return fromParameters;
    }

}
