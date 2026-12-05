package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.VendorRequestDTO;
import pt.finances.management.dto.VendorResponseDTO;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.invoice.parser.PortugueseNifValidator;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.VendorRepository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class VendorService {

    private final CurrentUserService currentUserService;
    private final VendorRepository vendorRepository;
    private final InvoiceProductDocumentRepository documentRepository;
    private final ChangeHistoryService changeHistoryService;
    private final PortugueseNifValidator nifValidator = new PortugueseNifValidator();

    public VendorService(CurrentUserService currentUserService,
                         VendorRepository vendorRepository,
                         InvoiceProductDocumentRepository documentRepository,
                         ChangeHistoryService changeHistoryService) {
        this.currentUserService = currentUserService;
        this.vendorRepository = vendorRepository;
        this.documentRepository = documentRepository;
        this.changeHistoryService = changeHistoryService;
    }

    @Transactional(readOnly = true)
    public List<VendorResponseDTO> getCurrentUserVendors() {
        User user = currentUserService.getAccountOwner();
        Map<Long, Long> invoiceCounts = documentRepository.countDocumentsByVendor(user.getId()).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
        return vendorRepository.findAllByUserIdOrderByNameAsc(user.getId()).stream()
                .map(vendor -> toResponse(vendor, invoiceCounts.getOrDefault(vendor.getId(), 0L)))
                .toList();
    }

    @Transactional
    public VendorResponseDTO createVendorForCurrentUser(VendorRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        String name = normalizeRequiredText(request.getName(), 255, "Vendor name is required");
        vendorRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .ifPresent(existing -> {
                    throw new ConflictException("Vendor already exists");
                });
        Vendor vendor = vendorRepository.save(Vendor.builder()
                .name(name)
                .nif(normalizeNif(request.getNif()))
                .location(normalizeOptionalText(request.getLocation(), 255, "Vendor location must be 255 characters or fewer"))
                .user(user)
                .build());
        changeHistoryService.recordCreated(ChangeEntityType.VENDOR, vendor.getId(), vendor.getName(),
                ChangeSnapshots.vendor(vendor));
        return toResponse(vendor, 0L);
    }

    @Transactional
    public VendorResponseDTO updateVendorForCurrentUser(Long vendorId, VendorRequestDTO request) {
        User user = currentUserService.getAccountOwner();
        Vendor vendor = findCurrentUserVendor(user, vendorId);
        String name = normalizeRequiredText(request.getName(), 255, "Vendor name is required");
        vendorRepository.findByUserIdAndNameIgnoreCase(user.getId(), name)
                .filter(existing -> !existing.getId().equals(vendor.getId()))
                .ifPresent(existing -> {
                    throw new ConflictException("Vendor already exists");
                });
        Map<String, String> before = ChangeSnapshots.vendor(vendor);
        vendor.setName(name);
        vendor.setNif(normalizeNif(request.getNif()));
        vendor.setLocation(normalizeOptionalText(request.getLocation(), 255, "Vendor location must be 255 characters or fewer"));
        changeHistoryService.recordUpdated(ChangeEntityType.VENDOR, vendor.getId(), vendor.getName(),
                before, ChangeSnapshots.vendor(vendor));
        return toResponse(vendor, documentRepository.countByVendorId(vendor.getId()));
    }

    @Transactional
    public void deleteVendorForCurrentUser(Long vendorId) {
        User user = currentUserService.getAccountOwner();
        Vendor vendor = findCurrentUserVendor(user, vendorId);
        if (documentRepository.countByVendorId(vendor.getId()) > 0) {
            throw new ConflictException("Vendor is used by purchase invoices and cannot be deleted");
        }
        vendorRepository.delete(vendor);
        changeHistoryService.recordDeleted(ChangeEntityType.VENDOR, vendor.getId(), vendor.getName(),
                ChangeSnapshots.vendor(vendor));
    }

    /**
     * Resolves a vendor of the current user for other services (e.g. purchase invoices).
     */
    public Vendor requireCurrentUserVendor(User user, Long vendorId) {
        if (vendorId == null) {
            throw new IllegalArgumentException("Vendor is required");
        }
        return findCurrentUserVendor(user, vendorId);
    }

    private Vendor findCurrentUserVendor(User user, Long vendorId) {
        return vendorRepository.findByIdAndUserId(vendorId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Vendor not found"));
    }

    private String normalizeNif(String value) {
        String normalized = normalizeOptionalText(value, 20, "Vendor NIF must be 9 digits");
        if (normalized == null) {
            return null;
        }
        String digits = normalized.toUpperCase().startsWith("PT") ? normalized.substring(2) : normalized;
        digits = digits.replaceAll("[\\s.-]", "");
        if (!digits.matches("\\d{9}")) {
            throw new IllegalArgumentException("Vendor NIF must be 9 digits");
        }
        if (!nifValidator.hasValidChecksum(digits)) {
            throw new IllegalArgumentException("Vendor NIF is not a valid Portuguese NIF");
        }
        return digits;
    }

    private VendorResponseDTO toResponse(Vendor vendor, long purchaseInvoiceCount) {
        return new VendorResponseDTO(
                vendor.getId(),
                vendor.getName(),
                vendor.getNif(),
                vendor.getLocation(),
                purchaseInvoiceCount
        );
    }

    private String normalizeRequiredText(String value, int maxLength, String blankMessage) {
        String normalized = normalizeOptionalText(value, maxLength, blankMessage);
        if (normalized == null) {
            throw new IllegalArgumentException(blankMessage);
        }
        return normalized;
    }

    private String normalizeOptionalText(String value, int maxLength, String lengthMessage) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(lengthMessage);
        }
        return normalized;
    }
}
