
package com.codefather.flashsale.admin;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> createProduct(
            @RequestBody CreateProductRequest request) {

        UUID id = adminService.createProduct(
                request.name(),
                request.description(),
                request.regularPrice()
        );

        return Map.of("id", id);
    }

    @PutMapping("/products/{productId}/inventory")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateInventory(
            @PathVariable("productId") UUID productId,
            @RequestBody UpdateInventoryRequest request) {

        adminService.updateInventory(
                productId,
                request.availableQuantity()
        );
    }

    @PostMapping("/flash-sales")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> createFlashSale(
            @RequestBody CreateFlashSaleRequest request) {

        UUID id = adminService.createFlashSale(
                request.productId(),
                request.salePrice(),
                request.startsAt(),
                request.endsAt()
        );

        return Map.of("id", id);
    }

    public record CreateProductRequest(
            String name,
            String description,
            BigDecimal regularPrice
    ) {}

    public record UpdateInventoryRequest(
            Integer availableQuantity
    ) {}

    public record CreateFlashSaleRequest(
            UUID productId,
            BigDecimal salePrice,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt
    ) {}
}
