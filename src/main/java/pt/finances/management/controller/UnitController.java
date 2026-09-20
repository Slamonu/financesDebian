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
import pt.finances.management.dto.UnitRequestDTO;
import pt.finances.management.dto.UnitResponseDTO;
import pt.finances.management.service.UnitService;

import java.util.List;

@RestController
@RequestMapping("/api/units")
public class UnitController {

    private final UnitService unitService;

    public UnitController(UnitService unitService) {
        this.unitService = unitService;
    }

    @GetMapping
    public List<UnitResponseDTO> getUnits() {
        return unitService.getCurrentUserUnits();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UnitResponseDTO createUnit(@Valid @RequestBody UnitRequestDTO request) {
        return unitService.createUnitForCurrentUser(request);
    }

    @PutMapping("/{unitId}")
    public UnitResponseDTO updateUnit(@PathVariable Long unitId,
                                      @Valid @RequestBody UnitRequestDTO request) {
        return unitService.updateUnitForCurrentUser(unitId, request);
    }

    @DeleteMapping("/{unitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUnit(@PathVariable Long unitId) {
        unitService.deleteUnitForCurrentUser(unitId);
    }
}
