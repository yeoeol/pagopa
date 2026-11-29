package com.commerce.pagopa.catalog.domain;

import org.springframework.test.util.ReflectionTestUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.commerce.pagopa.global.exception.BusinessException;
import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.support.fixture.CategoryFixture;
import com.commerce.pagopa.support.fixture.ProductFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    @DisplayName("재고가 1 이상인 SOLD_OUT 상품은 품절 해제하면 ACTIVE가 된다")
    void resumeSale_soldOutWithStock_becomesActive() {
        Product product = product(ProductStatus.SOLD_OUT);

        product.resumeSale();

        assertThat(product.getStatus()).isEqualTo(ProductStatus.ACTIVE);
        assertThat(product.getStockQuantity()).isEqualTo(STOCK);
    }

    @Test
    @DisplayName("품절 후 재고를 복구한 상품은 품절 해제하면 ACTIVE가 된다")
    void decreaseIncreaseThenResume_becomesActive() {
        Product product = product(ProductStatus.ACTIVE);
        product.decreaseStock(STOCK);
        product.increaseStock(1);

        product.resumeSale();

        assertThat(product.getStockQuantity()).isEqualTo(1);
        assertThat(product.getStatus()).isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    @DisplayName("재고가 0인 SOLD_OUT 상품은 품절 해제할 수 없다 (PRODUCT_OUT_OF_STOCK)")
    void resumeSale_soldOutZeroStock_throws() {
        Product product = product(ProductStatus.ACTIVE);
        product.decreaseStock(STOCK);

        assertThatThrownBy(product::resumeSale)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PRODUCT_OUT_OF_STOCK);
        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD_OUT);
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = {"ACTIVE", "HIDDEN", "INACTIVE"})
    @DisplayName("SOLD_OUT이 아닌 상품은 품절 해제할 수 없고 상태를 유지한다 (PRODUCT_NOT_SOLD_OUT)")
    void resumeSale_notSoldOut_throws(ProductStatus status) {
        Product product = product(status);

        assertThatThrownBy(product::resumeSale)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PRODUCT_NOT_SOLD_OUT);
        assertThat(product.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = {"HIDDEN", "INACTIVE"})
    @DisplayName("재고가 0이어도 SOLD_OUT이 아니면 상태 오류(PRODUCT_NOT_SOLD_OUT)를 먼저 던진다")
    void resumeSale_notSoldOutZeroStock_throwsNotSoldOut(ProductStatus status) {
        Product product = product(status);
        product.decreaseStock(STOCK);

        assertThatThrownBy(product::resumeSale)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PRODUCT_NOT_SOLD_OUT);
    }

    private Product product(ProductStatus status) {
        Product product = ProductFixture.aProduct(CategoryFixture.aRoot(), 1L, STOCK);
        ReflectionTestUtils.setField(product, "id", 1L);
        ReflectionTestUtils.setField(product, "status", status);
        return product;
    }
}
