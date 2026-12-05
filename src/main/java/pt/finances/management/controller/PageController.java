package pt.finances.management.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {

    @GetMapping
    public String root() {
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/dashboard")
    public String dashboard() {
        return "dashboard";
    }

    @GetMapping("/expenses")
    public String expenses() {
        return "expenses";
    }

    @GetMapping("/incomes")
    public String incomes() {
        return "incomes";
    }

    @GetMapping("/categories")
    public String categories() {
        return "categories";
    }

    @GetMapping("/products")
    public String products() {
        return "products";
    }

    @GetMapping("/vendors")
    public String vendors() {
        return "vendors";
    }

    @GetMapping("/invoice-products")
    public String invoiceProducts() {
        return "invoice-products";
    }

    @GetMapping("/ai/invoice-reader")
    public String aiInvoiceReader() {
        return "ai-invoice-reader";
    }

    @GetMapping("/account")
    public String account() {
        return "account";
    }

    @GetMapping("/history")
    public String history() {
        return "history";
    }

    @GetMapping("/workspace")
    public String workspace() {
        return "redirect:/dashboard";
    }
}
