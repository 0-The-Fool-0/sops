package edu.sops.tenderweb;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.Map;
@Controller
public class TenderWebController {
    private final RestClient service;
    @Value("${service.registry.url}") private String registryUrl;
    @Value("${payment.service.url}") private String paymentUrl;
    public TenderWebController(@Value("${tender.service.url}") String url){service=RestClient.builder().baseUrl(url).build();}
    @GetMapping("/") public String index(Model model,HttpSession session){
        try{model.addAttribute("tenders",service.get().uri("/api/tenders").retrieve().body(Object[].class));}
        catch(Exception e){model.addAttribute("tenders",new Object[0]);model.addAttribute("loadError","Не удалось получить тендеры: прикладной сервис недоступен.");}
        model.addAttribute("registryUrl",registryUrl);model.addAttribute("paymentUrl",paymentUrl);model.addAttribute("integrationReady",false);
        model.addAttribute("token",session.getAttribute("paymentToken"));model.addAttribute("tokenMethod",session.getAttribute("paymentMethod"));return "index";
    }
    @PostMapping("/tenders") public String create(@RequestParam Map<String,String> f,HttpSession s,RedirectAttributes r){return save("POST","/api/tenders",f,s,"createTender",r);}
    @PostMapping("/tenders/{id}") public String update(@PathVariable long id,@RequestParam Map<String,String> f,HttpSession s,RedirectAttributes r){return save("PUT","/api/tenders/"+id,f,s,"updateTender",r);}
    private String save(String verb,String path,Map<String,String> f,HttpSession s,String paidMethod,RedirectAttributes r){
        try{String token=(String)s.getAttribute("paymentToken");service.method(HttpMethod.valueOf(verb)).uri(path).header("X-Payment-Token",token==null?"":token).contentType(MediaType.APPLICATION_JSON).body(Map.of("title",f.getOrDefault("title",""),"organizer",f.getOrDefault("organizer",""),"submissionDeadline",f.getOrDefault("submissionDeadline",""),"status",f.getOrDefault("status",""))).retrieve().toBodilessEntity();r.addFlashAttribute("message","Изменения сохранены.");}
        catch(Exception e){r.addFlashAttribute("error","Сохранить не удалось. Проверьте, что оплачен метод "+paidMethod+" и действует токен.");}return "redirect:/";
    }
    @PostMapping("/tenders/{id}/delete") public String delete(@PathVariable long id,RedirectAttributes r){try{service.delete().uri("/api/tenders/{id}",id).retrieve().toBodilessEntity();r.addFlashAttribute("message","Запись удалена.");}catch(Exception e){r.addFlashAttribute("error","Удалить запись не удалось.");}return "redirect:/";}
    @PostMapping("/integration/payment") public String payment(RedirectAttributes r){r.addFlashAttribute("error","Оплата не подключена: контракт API Render пока не удалось проверить. Токен не создан.");return "redirect:/";}
    @PostMapping("/integration/registry") public String registry(RedirectAttributes r){r.addFlashAttribute("error","Каталог не подключён: контракт API Render пока не удалось проверить.");return "redirect:/";}
}
