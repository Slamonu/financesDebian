package pt.finances.management.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.ChangeLogEntryDTO;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.service.ChangeHistoryService;

import java.util.List;
import java.util.Locale;

/** The shared account's change history, newest first (#94). */
@RestController
@RequestMapping("/api/history")
public class ChangeHistoryController {

    private final ChangeHistoryService changeHistoryService;

    public ChangeHistoryController(ChangeHistoryService changeHistoryService) {
        this.changeHistoryService = changeHistoryService;
    }

    @GetMapping
    public List<ChangeLogEntryDTO> getHistory(@RequestParam(required = false) Long personId,
                                              @RequestParam(required = false) String entityType,
                                              @RequestParam(required = false) Integer limit) {
        return changeHistoryService.getHistory(personId, parseEntityType(entityType), limit);
    }

    private static ChangeEntityType parseEntityType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return ChangeEntityType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unknown kind of record: " + value.trim());
        }
    }
}
