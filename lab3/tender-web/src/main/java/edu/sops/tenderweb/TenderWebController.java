package edu.sops.tenderweb;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
public class TenderWebController {
    private static final String SERVICE_NAME = "TenderService";
    private static final String CREATE = "createTender";
    private static final String UPDATE = "updateTender";
    private final RestClient service;
    private final RestClient registry;
    private final RestClient paymentService;
    private final String registryUrl;
    private final String paymentUrl;

    public record CatalogService(String name, String baseUrl, String description, List<CatalogMethod> methods) {}
    public record CatalogMethod(String name, String httpMethod, String path, String description,
                                BigDecimal price, List<CatalogParameter> parameters) {}
    public record CatalogParameter(String name, String type, String location, boolean required) {}

    public TenderWebController(@Value("${tender.service.url}") String serviceUrl,
                               @Value("${service.registry.url}") String registryUrl,
                               @Value("${payment.service.url}") String paymentUrl) {
        this.registryUrl = registryUrl;
        this.paymentUrl = paymentUrl;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(90));
        RestClient.Builder client = RestClient.builder().requestFactory(factory);
        service = client.baseUrl(serviceUrl).build();
        registry = client.baseUrl(registryUrl).build();
        paymentService = client.baseUrl(paymentUrl).build();
    }

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "false") boolean catalog, Model model) {
        try {
            model.addAttribute("tenders", service.get().uri("/api/tenders").retrieve().body(Object[].class));
        } catch (RestClientException e) {
            model.addAttribute("loadError", "Не удалось получить список тендеров.");
        }
        model.addAttribute("registryUrl", registryUrl);
        model.addAttribute("paymentUrl", paymentUrl);
        if (catalog) {
            try {
                CatalogService[] services = registry.get().uri("/api/services").retrieve().body(CatalogService[].class);
                if (services == null) {
                    model.addAttribute("catalogError", "Регистр вернул пустой ответ.");
                } else {
                    model.addAttribute("catalogServices", services);
                }
            } catch (RestClientException e) {
                model.addAttribute("catalogError", "Не удалось загрузить каталог из регистра.");
            }
        }
        return "index";
    }

    @PostMapping("/integration/registry")
    public String registry() {
        return "redirect:/?catalog=true";
    }

    private static String tokenKey(String firm, String method) {
        return "payment." + SERVICE_NAME + "." + method + "." + firm;
    }

    @PostMapping("/integration/payment")
    public String payment(@RequestParam String organization, @RequestParam String method,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          HttpSession session, RedirectAttributes redirect) {
        String firm = organization.trim();
        if (firm.isEmpty() || !Set.of(CREATE, UPDATE).contains(method) || to.isBefore(from)) {
            redirect.addFlashAttribute("error", "Проверьте фирму, метод и границы периода оплаты.");
            return "redirect:/";
        }
        Map<String, String> request = Map.of("firmId", firm, "serviceName", SERVICE_NAME,
                "methodName", method, "dateFrom", from + "T00:00:00", "dateTo", to + "T23:59:59");
        try {
            ResponseEntity<JsonNode> response = paymentService.post().uri("/api/payment/pay")
                    .contentType(MediaType.APPLICATION_JSON).body(request).retrieve().toEntity(JsonNode.class);
            JsonNode body = response.getBody();
            if (response.getStatusCode().is2xxSuccessful() && body != null && body.path("success").isBoolean()
                    && body.path("success").booleanValue() && body.path("token").isTextual()
                    && !body.path("token").textValue().isBlank()) {
                session.setAttribute(tokenKey(firm, method), body.get("token").textValue());
                redirect.addFlashAttribute("message", "Получен токен для " + firm + " и метода " + method + ".");
            } else {
                redirect.addFlashAttribute("error", "Оплата не подтверждена. Проверьте фирму, метод и период.");
            }
        } catch (RestClientException e) {
            redirect.addFlashAttribute("error", "Не получено подтверждение оплаты от сервиса оплаты.");
        }
        return "redirect:/";
    }

    @PostMapping("/tenders")
    public String create(@RequestParam Map<String, String> form, HttpSession session, RedirectAttributes redirect) {
        return save(HttpMethod.POST, "/api/tenders", form, session, CREATE, redirect);
    }

    @PostMapping("/tenders/{id}")
    public String update(@PathVariable long id, @RequestParam Map<String, String> form,
                         HttpSession session, RedirectAttributes redirect) {
        return save(HttpMethod.PUT, "/api/tenders/" + id, form, session, UPDATE, redirect);
    }

    private String save(HttpMethod verb, String path, Map<String, String> form, HttpSession session,
                        String method, RedirectAttributes redirect) {
        String firm = form.getOrDefault("organizer", "").trim();
        String token = (String) session.getAttribute(tokenKey(firm, method));
        try {
            RestClient.RequestBodySpec request = service.method(verb).uri(path).contentType(MediaType.APPLICATION_JSON);
            if (token != null) {
                request.header("X-Payment-Token", token);
            }
            request.body(Map.of("title", form.getOrDefault("title", ""), "organizer", firm,
                    "submissionDeadline", form.getOrDefault("submissionDeadline", ""),
                    "status", form.getOrDefault("status", ""))).retrieve().toBodilessEntity();
            redirect.addFlashAttribute("message", "Изменения сохранены.");
        } catch (HttpClientErrorException e) {
            redirect.addFlashAttribute("error", e.getStatusCode() == HttpStatus.FORBIDDEN
                    ? "Отказ в доступе (403). Для фирмы требуется действующее подтверждение оплаты метода " + method + "."
                    : "Прикладной сервис отклонил запрос на сохранение.");
        } catch (RestClientException e) {
            redirect.addFlashAttribute("error", "Не удалось сохранить тендер.");
        }
        return "redirect:/";
    }

    @PostMapping("/tenders/{id}/delete")
    public String delete(@PathVariable long id, RedirectAttributes redirect) {
        try {
            service.delete().uri("/api/tenders/{id}", id).retrieve().toBodilessEntity();
            redirect.addFlashAttribute("message", "Запись удалена.");
        } catch (RestClientException e) {
            redirect.addFlashAttribute("error", "Удалить запись не удалось.");
        }
        return "redirect:/";
    }
}
