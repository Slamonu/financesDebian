package pt.finances.management.controller;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import pt.finances.management.dto.FinanceDTO;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;
import pt.finances.management.service.FinanceService;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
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
        //TODO: create proper logging
        addFinanceChart(model);
        return "dashboard";
    }

    @GetMapping("registerFinance")
    public String registerFinance(Model model) {
        addFinanceChart(model);
        //TODO: create proper logging
        return "registerFinance";
    }

    private void addFinanceChart(Model model) {
        ObjectMapper mapper = new ObjectMapper();
        model.addAttribute("financeDataJson", mapper.writeValueAsString(financeService.getMainChartDTO()));
    }

    public ResponseEntity<List<FinanceDTO>> getFinances() {
        return ResponseEntity.ok(financeService.getFinances());
    }

    @PostMapping("register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody RegisterRequestDTO registerRequestDTO) {
        try {
            Map<String, Object> response = new HashMap<>();
            financeService.registerFinance(registerRequestDTO);

            response.put("timestamp", LocalDateTime.now());
            response.put("status", HttpStatus.CREATED.value());
            response.put("message", "User created");

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            //TODO: create proper logging
            e.printStackTrace();
            Map<String, Object> response = new HashMap<>();
            response.put("timestamp", LocalDateTime.now());
            response.put("status", HttpStatus.INTERNAL_SERVER_ERROR);
            response.put("message", e.getMessage());
            response.put("cause", e.getCause().toString());

            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }

    }
}
