package com.commerce.pagopa.catalog.domain;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;

import lombok.*;

import com.commerce.pagopa.global.entity.BaseTimeEntity;
import com.commerce.pagopa.global.exception.BusinessException;
import com.commerce.pagopa.global.response.ErrorCode;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString(onlyExplicitlyIncluded = true)
@Table(
        name = "product",
        indexes = {
                @Index(
                        name = "idx_product_name_created_at_product_id",
                        columnList = "name, created_at desc, product_id desc"
                ),
                @Index(
                        name = "idx_product_created_at_product_id",
                        columnList = "created_at desc, product_id desc"
                )
        }
)
public class Product extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @ToString.Include
    @Column(
            name = "product_id",
            nullable = false
    )
    private Long id;

    @ToString.Include
    @Column(
            name = "name",
            length = 100,
            nullable = false
    )
    private String name;

    @ToString.Include
    @Column(
            name = "description",
            length = 255,
            nullable = true
    )
    private String description;

    @ToString.Include
    @Column(
            name = "price",
            nullable = false
    )
    private Integer price;

    @ToString.Include
    @Column(
            name = "stock_quantity",
            nullable = false
    )
    private int stockQuantity = 0;

    @ToString.Include
    @Enumerated(EnumType.STRING)
    @Column(
            name = "status",
            length = 20,
            nullable = false
    )
    private ProductStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "category_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_product_category")
    )
    private Category category;

    @Column(
            name = "seller_id",
            nullable = false
    )
    private Long sellerId;

    @OneToMany(
            mappedBy = "product",
            cascade = {CascadeType.PERSIST, CascadeType.REMOVE},
            orphanRemoval = true
    )
    @OrderBy("displayOrder ASC")
    private final List<ProductImage> images = new ArrayList<>();

    @Builder(access = AccessLevel.PRIVATE)
    private Product(
            String name, String description, Integer price, Integer stockQuantity, ProductStatus status,
            Category category, Long sellerId
    ) {
        this.name = name;
        this.description = description;
        this.price = price;
        this.stockQuantity = stockQuantity;
        this.status = status;
        this.category = category;
        this.sellerId = sellerId;
    }

    public static Product create(
            String name,
            String description,
            Integer price,
            Integer stockQuantity,
            Category category,
            Long sellerId
    ) {
        return Product.builder()
                .name(name)
                .description(description)
                .price(price)
                .stockQuantity(stockQuantity)
                .status(ProductStatus.ACTIVE)
                .category(category)
                .sellerId(sellerId)
                .build();
    }

    public void addImage(ProductImage image) {
        this.images.add(image);
        image.assignProduct(this);
    }

    // 재고만 변경한다. 상태 변경(SOLD_OUT 해제 포함)은 명시적 API로만 한다.
    public void increaseStock(int quantity) {
        this.stockQuantity += quantity;
    }

    // 상태 자동 변경은 ACTIVE → SOLD_OUT(재고 0)만 허용한다. HIDDEN·INACTIVE는 유지한다.
    public void decreaseStock(int quantity) {
        validateEnoughStock(quantity);
        this.stockQuantity -= quantity;
        if (this.stockQuantity <= 0 && this.status == ProductStatus.ACTIVE) {
            this.status = ProductStatus.SOLD_OUT;
        }
    }

    public void hide() {
        if (this.status == ProductStatus.HIDDEN) {
            throw new BusinessException(
                    ErrorCode.PRODUCT_ALREADY_HIDDEN,
                    "productId=%d".formatted(this.id)
            );
        }
        this.status = ProductStatus.HIDDEN;
    }

    // 품절 해제는 SOLD_OUT → ACTIVE만 허용한다. 상태를 먼저 확인하고, 재고가 0이면 해제하지 않는다.
    public void resumeSale() {
        if (this.status != ProductStatus.SOLD_OUT) {
            throw new BusinessException(
                    ErrorCode.PRODUCT_NOT_SOLD_OUT,
                    "productId=%d, 현재 상태=%s".formatted(this.id, this.status)
            );
        }
        if (this.stockQuantity <= 0) {
            throw new BusinessException(
                    ErrorCode.PRODUCT_OUT_OF_STOCK,
                    "productId=%d, 현재 재고=%d".formatted(this.id, this.stockQuantity)
            );
        }
        this.status = ProductStatus.ACTIVE;
    }

    private void validateEnoughStock(int quantity) {
        if (this.stockQuantity < quantity) {
            throw new BusinessException(
                    ErrorCode.PRODUCT_OUT_OF_STOCK,
                    "productId=%d, 현재 재고=%d, 요청 수량=%d".formatted(
                            this.id,
                            this.stockQuantity,
                            quantity
                    )
            );
        }
    }
}
