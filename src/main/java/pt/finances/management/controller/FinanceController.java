package pt.finances.management.controller;


import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.service.FinanceService;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Controller
@RequestMapping("/")
public class FinanceController {

    private final FinanceService financeService;

    public FinanceController(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("dashboard")
    public String home(Model model) {
        ObjectMapper mapper = new ObjectMapper();
        model.addAttribute("financeDataJson", mapper.writeValueAsString(financeService.getMainChartDTO()));
        return "dashboard";
    }

    @GetMapping("registerFinance")
    public String registerFinance(Model model) {
        return "registerFinance";
    }


    @PostMapping("register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody RegisterRequestDTO RegisterRequestDTO) {

        Map<String, Object> response = new HashMap<>();
        response.put("timestamp", LocalDateTime.now());
        response.put("status", 201);
        response.put("message", "User created");

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
