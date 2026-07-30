package pt.finances.management.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.CreateProfitRequestDTO;
import pt.finances.management.dto.ProfitResponseDTO;
import pt.finances.management.service.ProfitService;

import java.util.List;

@RestController
@RequestMapping("/api/profits")
public class ProfitController {

    private final ProfitService profitService;

    public ProfitController(ProfitService profitService) {
        this.profitService = profitService;
    }

    @GetMapping
    public List<ProfitResponseDTO> getProfits() {
        return profitService.getCurrentUserProfits();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProfitResponseDTO createProfit(@Valid @RequestBody CreateProfitRequestDTO request) {
        return profitService.createProfitForCurrentUser(request);
    }

    @GetMapping("/{profitId}")
    public ProfitResponseDTO getProfit(@PathVariable Long profitId) {
        return profitService.getCurrentUserProfitById(profitId);
    }

    @PutMapping("/{profitId}")
    public ProfitResponseDTO updateProfit(@PathVariable Long profitId,
                                          @Valid @RequestBody CreateProfitRequestDTO request) {
        return profitService.updateProfitForCurrentUser(profitId, request);
    }

    @DeleteMapping("/{profitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProfit(@PathVariable Long profitId) {
        profitService.deleteProfitForCurrentUser(profitId);
    }
}
