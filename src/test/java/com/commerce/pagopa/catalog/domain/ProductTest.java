package com.commerce.pagopa.catalog.domain;

import org.springframework.test.util.ReflectionTestUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.commerce.pagopa.support.fixture.CategoryFixture;
import com.commerce.pagopa.support.fixture.ProductFixture;

import static org.assertj.core.api.Assertions.assertThat;

class ProductTest {

    private static final int STOCK = 10;

    @Test
    @DisplayName("ACTIVE 상품의 재고가 0이 되면 SOLD_OUT으로 바뀐다")
    void decreaseStock_activeToZero_becomesSoldOut() {
        Product product = product(ProductStatus.ACTIVE);

        product.decreaseStock(STOCK);

        assertThat(product.getStockQuantity()).isZero();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD_OUT);
    }

    @Test
    @DisplayName("ACTIVE 상품의 재고가 남아 있으면 ACTIVE를 유지한다")
    void decreaseStock_activeRemaining_staysActive() {
        Product product = product(ProductStatus.ACTIVE);

        product.decreaseStock(STOCK - 1);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = {"HIDDEN", "INACTIVE"})
    @DisplayName("HIDDEN·INACTIVE 상품은 재고가 0이 되어도 상태를 유지한다")
    void decreaseStock_nonActiveToZero_keepsStatus(ProductStatus status) {
        Product product = product(status);

        product.decreaseStock(STOCK);

        assertThat(product.getStockQuantity()).isZero();
        assertThat(product.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = {"HIDDEN", "INACTIVE"})
    @DisplayName("HIDDEN·INACTIVE 상품은 재고를 0으로 줄였다가 복구해도 상태를 유지한다")
    void decreaseThenIncrease_nonActive_keepsStatus(ProductStatus status) {
        Product product = product(status);

        product.decreaseStock(STOCK);
        product.increaseStock(STOCK);

        assertThat(product.getStockQuantity()).isEqualTo(STOCK);
        assertThat(product.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(ProductStatus.class)
    @DisplayName("재고를 늘려도 상품 상태는 바뀌지 않는다 (SOLD_OUT 해제는 명시적 API로만)")
    void increaseStock_neverChangesStatus(ProductStatus status) {
        Product product = product(status);

        product.increaseStock(5);

        assertThat(product.getStockQuantity()).isEqualTo(STOCK + 5);
        assertThat(product.getStatus()).isEqualTo(status);
    }

    @Test
    @DisplayName("품절된 상품의 재고를 복구해도 SOLD_OUT을 유지한다")
    void decreaseThenIncrease_active_staysSoldOut() {
        Product product = product(ProductStatus.ACTIVE);

        product.decreaseStock(STOCK);
        product.increaseStock(STOCK);

        assertThat(product.getStockQuantity()).isEqualTo(STOCK);
        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD_OUT);
    }

    private Product product(ProductStatus status) {
        Product product = ProductFixture.aProduct(CategoryFixture.aRoot(), 1L, STOCK);
        ReflectionTestUtils.setField(product, "id", 1L);
        ReflectionTestUtils.setField(product, "status", status);
        return product;
    }
}
