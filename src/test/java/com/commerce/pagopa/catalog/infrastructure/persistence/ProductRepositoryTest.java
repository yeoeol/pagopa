package com.commerce.pagopa.catalog.infrastructure.persistence;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import jakarta.persistence.EntityManager;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.catalog.application.dto.request.ProductSearchCondition;
import com.commerce.pagopa.catalog.application.dto.response.ProductImageResponseDto;
import com.commerce.pagopa.catalog.application.dto.response.ProductResponseDto;
import com.commerce.pagopa.catalog.domain.*;
import com.commerce.pagopa.identity.domain.Role;
import com.commerce.pagopa.identity.domain.RoleRepository;
import com.commerce.pagopa.identity.domain.User;
import com.commerce.pagopa.identity.domain.UserRepository;
import com.commerce.pagopa.merchant.domain.Seller;
import com.commerce.pagopa.merchant.domain.SellerRepository;
import com.commerce.pagopa.support.fixture.*;
import com.commerce.pagopa.support.fixture.CategoryFixture.CategoryTree;
import com.commerce.pagopa.support.testcontainers.MySqlIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
@SpringBootTest
@MySqlIntegrationTest
class ProductRepositoryTest {

    @Autowired
    ProductRepository productRepository;
    @Autowired
    CategoryRepository categoryRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    RoleRepository roleRepository;
    @Autowired
    SellerRepository sellerRepository;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbcTemplate;

    private Category rootCategory;
    private Category middleCategory;
    private Category category;
    private User user;
    private final List<Product> products = new ArrayList<>();

    @BeforeEach
    void setUp() {
        roleRepository.save(RoleFixture.aRoleAdmin());
        Role sellerRole = roleRepository.save(RoleFixture.aRoleSeller());
        Role userRole = roleRepository.save(RoleFixture.aRoleUser());

        CategoryTree tree = CategoryFixture.aTree();
        categoryRepository.save(tree.root());
        rootCategory = tree.root();
        category = tree.leaf();
        middleCategory = category.getParent();

        user = UserFixture.aUser("product-repo-test");
        user.addUserRole(
                UserRoleFixture.aUserRole(
                        user,
                        userRole
                )
        );
        user.addUserRole(
                UserRoleFixture.aUserRole(
                        user,
                        sellerRole
                )
        );
        userRepository.save(user);

        Seller seller = sellerRepository.save(SellerFixture.aSeller(user.getId()));

        // 검색 테스트가 productA/B/C name으로 매칭하므로 fixture 디폴트 대신 명시 생성
        Product product1 = ProductFixture.aProduct(
                "productA",
                "descA",
                1000,
                10,
                category,
                seller.getId()
        );
        Product product2 = ProductFixture.aProduct(
                "productB",
                "descB",
                2000,
                20,
                category,
                seller.getId()
        );
        Product product3 = ProductFixture.aProduct(
                "productC",
                "descC",
                3000,
                30,
                category,
                seller.getId()
        );
        products.add(productRepository.save(product1));
        products.add(productRepository.save(product2));
        products.add(productRepository.save(product3));
    }

    @Test
    void searchProducts_one() {
        Page<Product> results = productRepository.searchProducts(
                new ProductSearchCondition("productA"),
                PageRequest.of(0, 20)
        );
        assertThat(results).hasSize(1);
        assertThat(results.getContent().getFirst()).isEqualTo(products.getFirst());
    }

    @Test
    void searchProducts_List() {
        Page<Product> results = productRepository.searchProducts(
                new ProductSearchCondition("pro"),
                PageRequest.of(0, 20)
        );
        assertThat(results.getContent()).hasSize(products.size());
    }

    @Test
    void searchProducts_paging_isNotAffectedByImageCount() {
        Product imgThree = saveProductWithImages("imgpage-3", 3);
        Product imgTwo = saveProductWithImages("imgpage-2", 2);
        Product imgNone = saveProductWithImages("imgpage-0", 0);
        entityManager.flush();
        entityManager.clear();

        ProductSearchCondition condition = new ProductSearchCondition("imgpage");
        Page<Product> firstPage = productRepository.searchProducts(condition, PageRequest.of(0, 2));
        Page<Product> secondPage = productRepository.searchProducts(condition, PageRequest.of(1, 2));

        assertThat(firstPage.getContent()).hasSize(2);
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(secondPage.getContent()).hasSize(1);
        assertThat(firstPage.getContent()).extracting(Product::getId)
                .containsExactly(imgNone.getId(), imgTwo.getId());
        assertThat(secondPage.getContent()).extracting(Product::getId)
                .containsExactly(imgThree.getId());
        assertThat(firstPage.getContent()).extracting(Product::getId)
                .doesNotContainAnyElementsOf(
                        secondPage.getContent().stream().map(Product::getId).toList()
                );
    }

    @Test
    void searchProducts_loadsImagesInDisplayOrder() {
        Product imgThree = saveProductWithImages("imgload-3", 3);
        Product imgTwo = saveProductWithImages("imgload-2", 2);
        Product imgNone = saveProductWithImages("imgload-0", 0);
        entityManager.flush();
        entityManager.clear();

        Page<Product> results = productRepository.searchProducts(
                new ProductSearchCondition("imgload"),
                PageRequest.of(0, 10)
        );

        List<ProductResponseDto> dtos = results.getContent().stream()
                .map(ProductResponseDto::from)
                .toList();

        assertThat(dtos).extracting(ProductResponseDto::productId)
                .containsExactly(imgNone.getId(), imgTwo.getId(), imgThree.getId());
        assertThat(dtos.get(0).productImages()).isEmpty();
        assertThat(dtos.get(1).productImages())
                .extracting(ProductImageResponseDto::imageUrl)
                .containsExactly("imgload-2-0.png", "imgload-2-1.png");
        assertThat(dtos.get(2).productImages())
                .extracting(ProductImageResponseDto::imageUrl)
                .containsExactly("imgload-3-0.png", "imgload-3-1.png", "imgload-3-2.png");
        assertThat(dtos.get(2).productImages())
                .extracting(ProductImageResponseDto::displayOrder)
                .containsExactly(0, 1, 2);
    }

    @Test
    void findAllByCategoryOrAncestorCategoryIdAndStatusIn_rootCategory() {
        Page<Product> results = productRepository.findAllByCategoryOrAncestorCategoryIdAndStatusIn(
                rootCategory.getId(),
                List.of(
                        ProductStatus.ACTIVE,
                        ProductStatus.SOLD_OUT
                ),
                PageRequest.of(
                        0,
                        10
                )
        );

        assertThat(results.getContent()).extracting(Product::getId)
                .containsExactlyInAnyOrderElementsOf(productIds());
    }

    @Test
    void findAllByCategoryOrAncestorCategoryIdAndStatusIn_middleCategory() {
        Page<Product> results = productRepository.findAllByCategoryOrAncestorCategoryIdAndStatusIn(
                middleCategory.getId(),
                List.of(
                        ProductStatus.ACTIVE,
                        ProductStatus.SOLD_OUT
                ),
                PageRequest.of(
                        0,
                        10
                )
        );

        assertThat(results.getContent()).extracting(Product::getId)
                .containsExactlyInAnyOrderElementsOf(productIds());
    }

    @Test
    void findAllByCategoryOrAncestorCategoryIdAndStatusIn_leafCategory() {
        Page<Product> results = productRepository.findAllByCategoryOrAncestorCategoryIdAndStatusIn(
                category.getId(),
                List.of(
                        ProductStatus.ACTIVE,
                        ProductStatus.SOLD_OUT
                ),
                PageRequest.of(
                        0,
                        10
                )
        );

        assertThat(results.getContent()).extracting(Product::getId)
                .containsExactlyInAnyOrderElementsOf(productIds());
    }

    @Test
    void findAllByCategoryOrAncestorCategoryIdAndStatusIn_notFoundCategory_returnsEmptyPage() {
        Page<Product> results = productRepository.findAllByCategoryOrAncestorCategoryIdAndStatusIn(
                -1L,
                List.of(
                        ProductStatus.ACTIVE,
                        ProductStatus.SOLD_OUT
                ),
                PageRequest.of(
                        0,
                        10
                )
        );

        assertThat(results).isEmpty();
    }

    @Test
    void findAllByCursor_returns_nextProducts_without_duplicates() {
        entityManager.flush();
        entityManager.clear();

        int limit = 2;
        List<Product> firstPage = productRepository.findAllByCursor(
                null,
                null,
                limit
        );

        Product lastProduct = firstPage.getLast();

        List<Product> secondPage = productRepository.findAllByCursor(
                lastProduct.getCreatedAt(),
                lastProduct.getId(),
                limit
        );

        assertThat(firstPage).hasSize(2);
        assertThat(secondPage).hasSize(1);
        assertThat(firstPage)
                .extracting(Product::getId)
                .doesNotContainAnyElementsOf(
                        secondPage.stream()
                                .map(Product::getId)
                                .toList()
                );
    }

    @Test
    void findAllByCursor_when_createdAt_is_same_and_over_boundary_returns_empty() {
        entityManager.flush();
        entityManager.clear();

        int limit = 10;
        List<Product> firstPage = productRepository.findAllByCursor(
                null,
                null,
                limit
        );

        Product lastProduct = firstPage.getLast();

        List<Product> secondPage = productRepository.findAllByCursor(
                lastProduct.getCreatedAt(),
                lastProduct.getId(),
                limit
        );

        assertThat(firstPage).hasSize(3);
        assertThat(secondPage).isEmpty();
        assertThat(firstPage)
                .extracting(Product::getId)
                .containsAnyElementsOf(
                        productIds()
                );
    }

    @Test
    void findAllByCursor_when_createdAt_is_same_returns_products_by_id_descending() {
        entityManager.flush();

        LocalDateTime sameCreatedAt = LocalDateTime.of(
                2026, 11, 2, 10, 0
        );

        products.forEach(product -> jdbcTemplate.update(
                """
                UPDATE product
                SET created_at = ?
                WHERE product_id = ?
                """,
                Timestamp.valueOf(sameCreatedAt),
                product.getId()
        ));

        entityManager.clear();

        List<Product> results = productRepository.findAllByCursor(
                null,
                null,
                products.size()
        );

        List<Long> expectedIds = products.stream()
                .map(Product::getId)
                .sorted(Comparator.reverseOrder())
                .toList();

        assertThat(results)
                .extracting(Product::getId)
                .containsExactlyElementsOf(expectedIds);
    }

    // displayOrder를 역순으로 추가해 @OrderBy 정렬이 적용되는지 확인할 수 있게 한다
    private Product saveProductWithImages(String name, int imageCount) {
        Product product = ProductFixture.aProduct(
                name,
                "desc",
                1000,
                10,
                category,
                products.getFirst().getSellerId()
        );
        for (int order = imageCount - 1; order >= 0; order--) {
            product.addImage(ProductImage.create(
                    name + "-" + order + ".png",
                    order,
                    order == 0,
                    product
            ));
        }
        return productRepository.save(product);
    }

    private List<Long> productIds() {
        return products.stream()
                .map(Product::getId)
                .toList();
    }
}
