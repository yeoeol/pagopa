package com.commerce.pagopa.merchant.presentation;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.catalog.domain.CategoryRepository;
import com.commerce.pagopa.catalog.domain.Product;
import com.commerce.pagopa.catalog.domain.ProductRepository;
import com.commerce.pagopa.identity.domain.Role;
import com.commerce.pagopa.identity.domain.RoleRepository;
import com.commerce.pagopa.identity.domain.User;
import com.commerce.pagopa.identity.domain.UserRepository;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.merchant.domain.Seller;
import com.commerce.pagopa.merchant.domain.SellerRepository;
import com.commerce.pagopa.support.fixture.CategoryFixture;
import com.commerce.pagopa.support.fixture.CategoryFixture.CategoryTree;
import com.commerce.pagopa.support.fixture.ProductFixture;
import com.commerce.pagopa.support.fixture.RoleFixture;
import com.commerce.pagopa.support.fixture.SellerFixture;
import com.commerce.pagopa.support.fixture.UserFixture;
import com.commerce.pagopa.support.fixture.UserRoleFixture;
import com.commerce.pagopa.support.testcontainers.DatabaseCleaner;
import com.commerce.pagopa.support.testcontainers.MySqlIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 소유권 검사(@PreAuthorize)가 상품을 잠금 없이 먼저 읽은 뒤 다른 트랜잭션이 재고를 바꾸는 상황을 재현한다.
 * 같은 요청이 영속성 컨텍스트를 공유하면(OSIV) 잠금 조회가 캐시된 옛 인스턴스를 돌려줘 차감된 재고를 덮어쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@MySqlIntegrationTest
class SellerProductStaleReadIntegrationTest {

    private static final String BASE_URL = "/api/v1/sellers/products";
    private static final int INITIAL_STOCK = 10;
    private static final int CONCURRENT_DECREASE = 3;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DatabaseCleaner databaseCleaner;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    // 소유권 검사의 extractOwnerId가 호출하는 지점. 여기서 다른 트랜잭션의 재고 차감을 끼워 넣는다.
    @MockitoSpyBean
    private SellerRepository sellerRepository;

    private User sellerUser;
    private Seller seller;
    private CategoryTree tree;

    @BeforeEach
    void setUp() throws SQLException {
        databaseCleaner.clean();

        Role userRole = roleRepository.save(RoleFixture.aRoleUser());
        Role sellerRole = roleRepository.save(RoleFixture.aRoleSeller());

        sellerUser = UserFixture.aUser("stale-read-seller");
        sellerUser.addUserRole(UserRoleFixture.aUserRole(sellerUser, userRole));
        sellerUser.addUserRole(UserRoleFixture.aUserRole(sellerUser, sellerRole));
        userRepository.save(sellerUser);

        seller = sellerRepository.save(SellerFixture.aSeller(sellerUser.getId()));

        tree = CategoryFixture.aTree();
        categoryRepository.save(tree.root());
    }

    @Test
    @DisplayName("숨김: 소유권 검사 뒤 다른 트랜잭션이 차감한 재고를 덮어쓰지 않는다")
    void hide_keepsStockDecreasedByOtherTransaction() throws Exception {
        Product product = productRepository.save(
                ProductFixture.aProduct(tree.leaf(), seller.getId(), INITIAL_STOCK)
        );
        decreaseStockInOtherTransactionDuringOwnerCheck(product.getId());

        mockMvc.perform(
                        patch(BASE_URL + "/{productId}", product.getId())
                                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                )
                .andExpect(status().isOk());

        assertThat(stockOf(product.getId())).isEqualTo(INITIAL_STOCK - CONCURRENT_DECREASE);
        assertThat(statusOf(product.getId())).isEqualTo("HIDDEN");
    }

    @Test
    @DisplayName("품절 해제: 소유권 검사 뒤 다른 트랜잭션이 차감한 재고를 덮어쓰지 않는다")
    void resume_keepsStockDecreasedByOtherTransaction() throws Exception {
        Product soldOut = ProductFixture.aProduct(tree.leaf(), seller.getId(), INITIAL_STOCK);
        soldOut.decreaseStock(INITIAL_STOCK); // ACTIVE → SOLD_OUT (재고 0)
        soldOut.increaseStock(INITIAL_STOCK); // 상태는 SOLD_OUT 유지, 재고 10
        Product product = productRepository.save(soldOut);
        decreaseStockInOtherTransactionDuringOwnerCheck(product.getId());

        mockMvc.perform(
                        patch(BASE_URL + "/{productId}/resume", product.getId())
                                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                )
                .andExpect(status().isOk());

        assertThat(stockOf(product.getId())).isEqualTo(INITIAL_STOCK - CONCURRENT_DECREASE);
        assertThat(statusOf(product.getId())).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("재고 추가: 소유권 검사 뒤 다른 트랜잭션이 차감한 재고 위에 더한다")
    void addStock_addsOnTopOfStockDecreasedByOtherTransaction() throws Exception {
        int addQuantity = 5;
        Product product = productRepository.save(
                ProductFixture.aProduct(tree.leaf(), seller.getId(), INITIAL_STOCK)
        );
        decreaseStockInOtherTransactionDuringOwnerCheck(product.getId());

        mockMvc.perform(
                        patch(BASE_URL + "/{productId}/stock", product.getId())
                                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"quantity\": %d}".formatted(addQuantity))
                )
                .andExpect(status().isOk());

        assertThat(stockOf(product.getId()))
                .isEqualTo(INITIAL_STOCK - CONCURRENT_DECREASE + addQuantity);
    }

    // 소유권 검사가 상품을 읽은 직후, 별도 스레드(별도 커넥션, 자동 커밋)에서 재고를 차감한다.
    private void decreaseStockInOtherTransactionDuringOwnerCheck(Long productId) {
        doAnswer(invocation -> {
            CompletableFuture.runAsync(
                    () -> jdbcTemplate.update(
                            "UPDATE product SET stock_quantity = stock_quantity - ? WHERE product_id = ?",
                            CONCURRENT_DECREASE,
                            productId
                    )
            ).join();
            return invocation.callRealMethod();
        }).when(sellerRepository).findByIdOrThrow(anyLong());
    }

    private String bearerToken() {
        return "Bearer " + jwtTokenProvider.generateAccessToken(
                sellerUser.getId(),
                sellerUser.getEmail(),
                List.of("ROLE_SELLER")
        );
    }

    private Integer stockOf(Long productId) {
        return jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product WHERE product_id = ?",
                Integer.class,
                productId
        );
    }

    private String statusOf(Long productId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM product WHERE product_id = ?",
                String.class,
                productId
        );
    }
}
