package pt.finances.management.controller;


import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import pt.finances.management.service.FinanceService;
import tools.jackson.databind.ObjectMapper;

@Controller
public class FinanceController {

    private final FinanceService financeService;

    public FinanceController(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/")

    public String home(Model model) {
        ObjectMapper mapper = new ObjectMapper();
        model.addAttribute("financeDataJson", mapper.writeValueAsString(financeService.getMainChartDTO()));
        return "dashboard";
    }
}
