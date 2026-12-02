package com.commerce.pagopa.ordering.presentation;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.catalog.domain.CategoryRepository;
import com.commerce.pagopa.catalog.domain.Product;
import com.commerce.pagopa.catalog.domain.ProductRepository;
import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.identity.domain.Role;
import com.commerce.pagopa.identity.domain.RoleRepository;
import com.commerce.pagopa.identity.domain.User;
import com.commerce.pagopa.identity.domain.UserRepository;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.merchant.domain.Seller;
import com.commerce.pagopa.merchant.domain.SellerRepository;
import com.commerce.pagopa.ordering.domain.order.Order;
import com.commerce.pagopa.ordering.domain.order.OrderRepository;
import com.commerce.pagopa.support.ControllerIntegrationTest;
import com.commerce.pagopa.support.fixture.CategoryFixture;
import com.commerce.pagopa.support.fixture.CategoryFixture.CategoryTree;
import com.commerce.pagopa.support.fixture.OrderFixture;
import com.commerce.pagopa.support.fixture.OrderItemFixture;
import com.commerce.pagopa.support.fixture.ProductFixture;
import com.commerce.pagopa.support.fixture.RoleFixture;
import com.commerce.pagopa.support.fixture.SellerFixture;
import com.commerce.pagopa.support.fixture.UserFixture;
import com.commerce.pagopa.support.fixture.UserRoleFixture;
import com.commerce.pagopa.support.testcontainers.DatabaseCleaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 소유권 검사(@PreAuthorize)가 주문을 잠금 없이 먼저 읽은 뒤 다른 트랜잭션이 주문 상태를 바꾸는 상황을 재현한다.
 * 같은 요청이 영속성 컨텍스트를 공유하면(OSIV) 잠금 조회가 캐시된 옛 인스턴스(PENDING_PAYMENT)를 돌려줘
 * 이미 확정·취소된 주문을 다시 취소하고 재고를 중복 복구한다.
 */
@ControllerIntegrationTest
class OrderCancelStaleReadIntegrationTest {

    private static final String BASE_URL = "/api/v1/orders";
    private static final int INITIAL_STOCK = 10;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DatabaseCleaner databaseCleaner;
    @PersistenceContext
    private EntityManager entityManager;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    // 소유권 검사가 주문을 로드하는 지점. 로드 직후 다른 트랜잭션의 상태 변경을 끼워 넣는다.
    @MockitoSpyBean
    private OrderRepository orderRepository;

    private User buyer;
    private Product product;
    private Order order;

    // 주문 생성은 OrderService.order 대신 픽스처 + cascade PERSIST로 한다.
    // order()는 재고를 차감하고 결제 흐름을 타므로, 기준 재고(INITIAL_STOCK)를 직접 통제하기 어렵다.
    @BeforeEach
    void setUp() throws SQLException {
        databaseCleaner.clean();

        Role userRole = roleRepository.save(RoleFixture.aRoleUser());
        Role sellerRole = roleRepository.save(RoleFixture.aRoleSeller());

        User sellerUser = UserFixture.aUser("stale-read-order-seller");
        sellerUser.addUserRole(UserRoleFixture.aUserRole(sellerUser, userRole));
        sellerUser.addUserRole(UserRoleFixture.aUserRole(sellerUser, sellerRole));
        userRepository.save(sellerUser);
        Seller seller = sellerRepository.save(SellerFixture.aSeller(sellerUser.getId()));

        buyer = UserFixture.aUser("stale-read-order-buyer");
        buyer.addUserRole(UserRoleFixture.aUserRole(buyer, userRole));
        userRepository.save(buyer);

        CategoryTree tree = CategoryFixture.aTree();
        categoryRepository.save(tree.root());
        product = productRepository.save(
                ProductFixture.aProduct(tree.leaf(), seller.getId(), INITIAL_STOCK)
        );

        Order newOrder = OrderFixture.anOrder(buyer.getId());
        newOrder.addOrderItem(
                OrderItemFixture.anOrderItem(product.getName(), 1000, product.getId(), newOrder)
        );
        order = orderRepository.save(newOrder);
    }

    @Test
    @DisplayName("소유권 검사 뒤 다른 트랜잭션이 결제 확정하면 취소하지 않고 재고도 복구하지 않는다")
    void cancel_rejectsOrderConfirmedByOtherTransaction() throws Exception {
        runInOtherTransactionAfterOrderLoad(
                "UPDATE orders SET status = 'CONFIRMED' WHERE order_id = ?"
        );

        mockMvc.perform(
                        patch(BASE_URL + "/{id}/cancel", order.getId())
                                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ORDER_CANNOT_CANCEL.getCode()));

        assertThat(statusOf(order.getId())).isEqualTo("CONFIRMED");
        assertThat(canceledAtOf(order.getId())).isNull();
        assertThat(stockOf(product.getId())).isEqualTo(INITIAL_STOCK);
    }

    @Test
    @DisplayName("소유권 검사 뒤 다른 트랜잭션이 이미 취소했으면 다시 취소하지 않고 재고를 중복 복구하지 않는다")
    void cancel_rejectsOrderCanceledByOtherTransaction() throws Exception {
        runInOtherTransactionAfterOrderLoad(
                "UPDATE orders SET status = 'CANCELED', canceled_at = NOW() WHERE order_id = ?"
        );

        mockMvc.perform(
                        patch(BASE_URL + "/{id}/cancel", order.getId())
                                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ORDER_CANNOT_CANCEL.getCode()));

        assertThat(statusOf(order.getId())).isEqualTo("CANCELED");
        assertThat(stockOf(product.getId())).isEqualTo(INITIAL_STOCK);
    }

    // 소유권 검사가 주문을 로드한 직후, 별도 스레드(별도 커넥션, 자동 커밋)에서 주문을 변경한다.
    // 취소 서비스는 findByIdForUpdate를 쓰므로 이 stub과 겹치지 않는다. 한 번만 실행되도록 가드한다.
    private void runInOtherTransactionAfterOrderLoad(String updateSql) {
        AtomicBoolean executed = new AtomicBoolean(false);
        doAnswer(invocation -> {
            // 리포지토리 spy는 JPA 프록시 위에 만들어져 callRealMethod가 불가하다.
            // 같은 트랜잭션의 공유 EntityManager로 로드하면 findById와 같은 영속성 컨텍스트 효과를 낸다.
            Object loaded = Optional.ofNullable(entityManager.find(Order.class, invocation.getArgument(0)));
            if (executed.compareAndSet(false, true)) {
                CompletableFuture.runAsync(
                        () -> jdbcTemplate.update(updateSql, order.getId())
                ).join();
            }
            return loaded;
        }).when(orderRepository).findById(anyLong());
    }

    private String bearerToken() {
        return "Bearer " + jwtTokenProvider.generateAccessToken(
                buyer.getId(),
                buyer.getEmail(),
                List.of("ROLE_USER")
        );
    }

    private Integer stockOf(Long productId) {
        return jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product WHERE product_id = ?",
                Integer.class,
                productId
        );
    }

    private String statusOf(Long orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM orders WHERE order_id = ?",
                String.class,
                orderId
        );
    }

    private Object canceledAtOf(Long orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT canceled_at FROM orders WHERE order_id = ?",
                Object.class,
                orderId
        );
    }
}
