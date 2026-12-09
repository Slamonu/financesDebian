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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.ProductLinkDTO;
import pt.finances.management.dto.VendorRequestDTO;
import pt.finances.management.dto.VendorResponseDTO;
import pt.finances.management.service.ProductLinkService;
import pt.finances.management.service.VendorService;

import java.util.List;

@RestController
@RequestMapping("/api/vendors")
public class VendorController {

    private final VendorService vendorService;
    private final ProductLinkService productLinkService;

    public VendorController(VendorService vendorService, ProductLinkService productLinkService) {
        this.vendorService = vendorService;
        this.productLinkService = productLinkService;
    }

    @GetMapping
    public List<VendorResponseDTO> getVendors() {
        return vendorService.getCurrentUserVendors();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VendorResponseDTO createVendor(@Valid @RequestBody VendorRequestDTO request) {
        return vendorService.createVendorForCurrentUser(request);
    }

    @PutMapping("/{vendorId}")
    public VendorResponseDTO updateVendor(@PathVariable Long vendorId,
                                          @Valid @RequestBody VendorRequestDTO request) {
        return vendorService.updateVendorForCurrentUser(vendorId, request);
    }

    /** The products remembered for these line texts at this vendor (#111); texts without a link are left out. */
    @GetMapping("/{vendorId}/product-links")
    public List<ProductLinkDTO> getProductLinks(@PathVariable Long vendorId,
                                                @RequestParam(value = "names", required = false) List<String> names) {
        return productLinkService.lookUp(vendorId, names);
    }

    @DeleteMapping("/{vendorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteVendor(@PathVariable Long vendorId) {
        vendorService.deleteVendorForCurrentUser(vendorId);
    }
}
