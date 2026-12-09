package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.ProductLinkDTO;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.ProductLink;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.repository.ProductLinkRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Remembers which catalog product a line read from an invoice was, per vendor, and offers it again (#111, INV-PUR-11).
 */
@Service
public class ProductLinkService {

    /* More texts than any receipt has lines; keeps one lookup from becoming a large IN query. */
    private static final int MAX_NAMES_PER_LOOKUP = 200;

    private final ProductLinkRepository productLinkRepository;
    private final CurrentUserService currentUserService;
    private final VendorService vendorService;

    public ProductLinkService(ProductLinkRepository productLinkRepository,
                              CurrentUserService currentUserService,
                              VendorService vendorService) {
        this.productLinkRepository = productLinkRepository;
        this.currentUserService = currentUserService;
        this.vendorService = vendorService;
    }

    /** Remembers that {@code sourceName} at {@code vendor} is {@code product}, replacing what was remembered before. */
    @Transactional
    public void remember(User owner, Vendor vendor, String sourceName, Product product) {
        String key = ProductLinkKeys.key(sourceName);
        if (owner == null || vendor == null || product == null || key == null) {
            return;
        }
        ProductLink link = productLinkRepository.findByUserIdAndVendorIdAndSourceKey(owner.getId(), vendor.getId(), key)
                .orElseGet(() -> ProductLink.builder().user(owner).vendor(vendor).sourceKey(key).build());
        link.setProduct(product);
        link.setUpdatedAt(Instant.now());
        productLinkRepository.save(link);
    }

    /** The remembered links of the current account's vendor for the given texts; texts without one are left out. */
    @Transactional(readOnly = true)
    public List<ProductLinkDTO> lookUp(Long vendorId, List<String> sourceNames) {
        User owner = currentUserService.getAccountOwner();
        Vendor vendor = vendorService.requireCurrentUserVendor(owner, vendorId);
        Map<String, String> keysByName = new LinkedHashMap<>();
        if (sourceNames != null) {
            sourceNames.stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .limit(MAX_NAMES_PER_LOOKUP)
                    .forEach(name -> {
                        String key = ProductLinkKeys.key(name);
                        if (key != null) {
                            keysByName.put(name, key);
                        }
                    });
        }
        if (keysByName.isEmpty()) {
            return List.of();
        }
        Map<String, Product> productsByKey = productLinkRepository
                .findByUserIdAndVendorIdAndSourceKeyIn(owner.getId(), vendor.getId(), keysByName.values()).stream()
                .collect(Collectors.toMap(ProductLink::getSourceKey, ProductLink::getProduct, (first, second) -> first));
        List<ProductLinkDTO> links = new ArrayList<>();
        keysByName.forEach((name, key) -> {
            Product product = productsByKey.get(key);
            if (product != null) {
                links.add(new ProductLinkDTO(name, product.getId(), product.getName()));
            }
        });
        return links;
    }
}
