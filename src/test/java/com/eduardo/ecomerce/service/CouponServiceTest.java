package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.coupon.Coupon;
import com.eduardo.ecomerce.domain.coupon.CouponRepository;
import com.eduardo.ecomerce.domain.coupon.CouponUsage;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.coupon.CouponInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.coupon.AvailableCouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponHighlightOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponValidationOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CouponServiceTest {

    /** 07/12/2026 12:00 em São Paulo. */
    private static final Instant NOW = Instant.parse("2026-12-07T15:00:00Z");

    @Mock
    private CouponRepository couponRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private UserRepository userRepository;

    private CouponService couponService;

    @BeforeEach
    void setUp() {
        couponService = serviceAt(NOW);
    }

    private CouponService serviceAt(Instant instant) {
        return new CouponService(couponRepository, orderRepository, userRepository, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private Coupon buildCoupon(UUID id, String code, String percent, boolean active) {
        Coupon coupon = new Coupon();
        coupon.setId(id);
        coupon.setCode(code);
        coupon.setDiscountPercent(new BigDecimal(percent));
        coupon.setActive(active);
        return coupon;
    }

    private Coupon activeCoupon(String code) {
        Coupon coupon = buildCoupon(UUID.randomUUID(), code, "10", true);
        when(couponRepository.findActiveByCodeForUpdate(code)).thenReturn(Optional.of(coupon));
        return coupon;
    }

    private static CouponInput input(String code, BigDecimal percent, Boolean active) {
        return new CouponInput(code, percent, active, null, null, null, null, null, null);
    }

    private User buildUser(UUID id, String name) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        return user;
    }


    // ---------- CRUD ----------

    @Test
    void shouldCreateCouponWithNormalizedCodeAndActiveByDefault() {
        CouponInput input = input("  teste10 ", new BigDecimal("10.00"), null);
        when(couponRepository.existsByCode("TESTE10")).thenReturn(false);

        CouponOutput output = couponService.create(input);

        ArgumentCaptor<Coupon> captor = ArgumentCaptor.forClass(Coupon.class);
        verify(couponRepository).save(captor.capture());
        Coupon saved = captor.getValue();

        assertThat(saved.getCode()).isEqualTo("TESTE10");
        assertThat(saved.getDiscountPercent()).isEqualByComparingTo("10.00");
        assertThat(saved.getActive()).isTrue();
        assertThat(saved.getFirstPurchaseOnly()).isFalse();
        assertThat(saved.getUser()).isNull();
        assertThat(saved.getMaxUses()).isNull();
        assertThat(saved.getMaxUsesPerUser()).isNull();
        assertThat(saved.getExpiresAt()).isNull();
        assertThat(output.code()).isEqualTo("TESTE10");
        assertThat(output.usesCount()).isZero();
    }

    @Test
    void shouldCreateInactiveCouponWhenRequested() {
        CouponInput input = input("BLACK", new BigDecimal("20"), false);
        when(couponRepository.existsByCode("BLACK")).thenReturn(false);

        CouponOutput output = couponService.create(input);

        assertThat(output.active()).isFalse();
    }

    @Test
    void shouldCreateFirstPurchaseCouponWithLimitsAndExpiryAtEndOfDayInSaoPaulo() {
        CouponInput input = new CouponInput("bemvindo10", new BigDecimal("10"), true,
                true, null, 500, 1, LocalDate.of(2026, 12, 31), null);
        when(couponRepository.existsByCode("BEMVINDO10")).thenReturn(false);

        CouponOutput output = couponService.create(input);

        assertThat(output.firstPurchaseOnly()).isTrue();
        assertThat(output.maxUses()).isEqualTo(500);
        assertThat(output.maxUsesPerUser()).isEqualTo(1);
        assertThat(output.expiresAt()).isEqualTo(OffsetDateTime.parse("2026-12-31T23:59:59-03:00"));
    }

    @Test
    void shouldAcceptExpiryTodayInSaoPauloEvenWhenUtcIsAlreadyTomorrow() {
        // 08/12 01:00 UTC = 07/12 22:00 em São Paulo
        CouponService lateNight = serviceAt(Instant.parse("2026-12-08T01:00:00Z"));
        when(couponRepository.existsByCode("HOJE")).thenReturn(false);

        CouponOutput output = lateNight.create(new CouponInput("HOJE", new BigDecimal("10"), true,
                null, null, null, null, LocalDate.of(2026, 12, 7), null));

        assertThat(output.expiresAt()).isEqualTo(OffsetDateTime.parse("2026-12-07T23:59:59-03:00"));
    }

    @Test
    void shouldRejectExpiryInThePast() {
        when(couponRepository.existsByCode("VELHO")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class, () -> couponService.create(
                new CouponInput("VELHO", new BigDecimal("10"), true,
                        null, null, null, null, LocalDate.of(2026, 12, 6), null)));

        assertThat(ex.getMessage()).isEqualTo("A validade do cupom não pode ser uma data passada");
        verify(couponRepository, never()).save(any());
    }

    @Test
    void shouldLinkCouponToUserWhenUserIdIsInformed() {
        UUID userId = UUID.randomUUID();
        when(couponRepository.existsByCode("ANA10")).thenReturn(false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "Ana")));

        CouponOutput output = couponService.create(new CouponInput("ANA10", new BigDecimal("10"), true,
                null, userId, null, null, null, null));

        assertThat(output.userId()).isEqualTo(userId);
    }

    @Test
    void shouldRejectCouponForMissingUser() {
        UUID userId = UUID.randomUUID();
        when(couponRepository.existsByCode("ANA10")).thenReturn(false);
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> couponService.create(
                new CouponInput("ANA10", new BigDecimal("10"), true, null, userId, null, null, null, null)));
        verify(couponRepository, never()).save(any());
    }

    @Test
    void shouldRejectDuplicateCodeOnCreate() {
        CouponInput input = input("teste10", new BigDecimal("10"), null);
        when(couponRepository.existsByCode("TESTE10")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> couponService.create(input));

        assertThat(ex.getMessage()).contains("TESTE10");
        verify(couponRepository, never()).save(any());
    }

    @Test
    void shouldUpdateCouponKeepingActiveWhenNull() {
        UUID id = UUID.randomUUID();
        Coupon coupon = buildCoupon(id, "TESTE10", "10", false);
        when(couponRepository.findById(id)).thenReturn(Optional.of(coupon));
        when(couponRepository.existsByCodeAndIdNot("TESTE15", id)).thenReturn(false);
        when(orderRepository.countByCouponIdAndStatusNot(id, OrderStatus.CANCELLED)).thenReturn(3L);

        CouponOutput output = couponService.update(id, input("teste15", new BigDecimal("15"), null));

        assertThat(output.code()).isEqualTo("TESTE15");
        assertThat(output.discountPercent()).isEqualByComparingTo("15");
        assertThat(output.active()).isFalse();
        assertThat(output.usesCount()).isEqualTo(3);
    }

    @Test
    void shouldReactivateCouponOnUpdate() {
        UUID id = UUID.randomUUID();
        Coupon coupon = buildCoupon(id, "TESTE10", "10", false);
        when(couponRepository.findById(id)).thenReturn(Optional.of(coupon));
        when(couponRepository.existsByCodeAndIdNot("TESTE10", id)).thenReturn(false);

        CouponOutput output = couponService.update(id, input("TESTE10", new BigDecimal("10"), true));

        assertThat(output.active()).isTrue();
    }

    @Test
    void shouldRejectCodeOfAnotherCouponOnUpdate() {
        UUID id = UUID.randomUUID();
        when(couponRepository.findById(id)).thenReturn(Optional.of(buildCoupon(id, "TESTE10", "10", true)));
        when(couponRepository.existsByCodeAndIdNot("OUTRO", id)).thenReturn(true);

        assertThrows(BusinessException.class,
                () -> couponService.update(id, input("outro", new BigDecimal("10"), null)));
        verify(couponRepository, never()).save(any());
    }

    @Test
    void shouldThrowNotFoundWhenUpdatingMissingCoupon() {
        UUID id = UUID.randomUUID();
        when(couponRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> couponService.update(id, input("TESTE10", new BigDecimal("10"), null)));
    }

    @Test
    void shouldDeactivateInsteadOfDeleting() {
        UUID id = UUID.randomUUID();
        Coupon coupon = buildCoupon(id, "TESTE10", "10", true);
        when(couponRepository.findById(id)).thenReturn(Optional.of(coupon));

        couponService.deactivate(id);

        assertThat(coupon.getActive()).isFalse();
        verify(couponRepository).save(coupon);
        verify(couponRepository, never()).delete(any());
        verify(couponRepository, never()).deleteById(any());
    }

    @Test
    void shouldThrowNotFoundWhenCouponDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(couponRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> couponService.findById(id));
    }

    @Test
    void shouldListCouponsWithUsesCountFromSingleQuery() {
        Coupon used = buildCoupon(UUID.randomUUID(), "USADO", "10", true);
        Coupon unused = buildCoupon(UUID.randomUUID(), "NOVO", "10", true);
        CouponUsage usage = new CouponUsage() {
            public UUID getCouponId() { return used.getId(); }
            public Long getUses() { return 4L; }
        };
        PageRequest pageable = PageRequest.of(0, 20);
        when(couponRepository.findAllByOrderByCreatedAtDesc(pageable))
                .thenReturn(new PageImpl<>(List.of(used, unused), pageable, 2));
        when(couponRepository.countUsesByCouponIds(List.of(used.getId(), unused.getId()))).thenReturn(List.of(usage));

        PageResponse<CouponOutput> page = couponService.findAll(pageable);

        assertThat(page.content()).extracting(CouponOutput::usesCount).containsExactly(4L, 0L);
        verify(orderRepository, never()).countByCouponIdAndStatusNot(any(), any());
    }


    // ---------- Elegibilidade ----------

    @Test
    void shouldValidateLegacyCouponWithoutLimits() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = buildCoupon(UUID.randomUUID(), "TESTE10", "10", true);
        when(couponRepository.findByCodeAndActiveTrue("TESTE10")).thenReturn(Optional.of(coupon));

        CouponValidationOutput output = couponService.validateForCheckout("  teste10 ", userId);

        assertThat(output.code()).isEqualTo("TESTE10");
        assertThat(output.discountPercent()).isEqualByComparingTo("10");
        assertThat(output.firstPurchaseOnly()).isFalse();
        assertThat(output.expiresAt()).isNull();
        verify(orderRepository, never()).existsByUserIdAndStatusIn(any(), any());
        verify(orderRepository, never()).countByCouponIdAndStatusNot(any(), any());
    }

    @Test
    void shouldRejectInactiveOrMissingCoupon() {
        when(couponRepository.findActiveByCodeForUpdate("NAOEXISTE")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.resolveForOrder("naoexiste", UUID.randomUUID()));

        assertThat(ex.getMessage()).isEqualTo("Cupom inválido");
    }

    @Test
    void shouldRejectBlankCodeWithoutQueryingDatabase() {
        assertThrows(BusinessException.class, () -> couponService.resolveForOrder("   ", UUID.randomUUID()));
        assertThrows(BusinessException.class, () -> couponService.resolveForOrder(null, UUID.randomUUID()));
        assertThrows(BusinessException.class, () -> couponService.validateForCheckout(" ", UUID.randomUUID()));

        verify(couponRepository, never()).findActiveByCodeForUpdate(anyString());
        verify(couponRepository, never()).findByCodeAndActiveTrue(anyString());
    }

    @Test
    void shouldAcceptCouponUntilLastSecondOfExpiryDay() {
        Coupon coupon = activeCoupon("NATAL");
        coupon.setExpiresAt(OffsetDateTime.parse("2026-12-24T23:59:59-03:00"));

        Coupon resolved = serviceAt(Instant.parse("2026-12-25T02:59:59Z")).resolveForOrder("NATAL", UUID.randomUUID());

        assertThat(resolved).isSameAs(coupon);
    }

    @Test
    void shouldRejectExpiredCoupon() {
        Coupon coupon = activeCoupon("NATAL");
        coupon.setExpiresAt(OffsetDateTime.parse("2026-12-24T23:59:59-03:00"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> serviceAt(Instant.parse("2026-12-25T03:00:00Z")).resolveForOrder("NATAL", UUID.randomUUID()));

        assertThat(ex.getMessage()).isEqualTo("Este cupom expirou");
    }

    @Test
    void shouldRejectPersonalCouponOfAnotherUser() {
        Coupon coupon = activeCoupon("VOLTA-ANA-7K2Q");
        coupon.setUser(buildUser(UUID.randomUUID(), "Ana"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.resolveForOrder("VOLTA-ANA-7K2Q", UUID.randomUUID()));

        assertThat(ex.getMessage()).isEqualTo("Este cupom não é válido para sua conta");
    }

    @Test
    void shouldAcceptPersonalCouponOfSameUser() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = activeCoupon("VOLTA-ANA-7K2Q");
        coupon.setUser(buildUser(userId, "Ana"));

        assertThat(couponService.resolveForOrder("VOLTA-ANA-7K2Q", userId)).isSameAs(coupon);
    }

    @Test
    void shouldRejectFirstPurchaseCouponForCustomerWithPaidOrder() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = activeCoupon("BEMVINDO10");
        coupon.setFirstPurchaseOnly(true);
        when(orderRepository.existsByUserIdAndStatusIn(userId, CouponService.PURCHASED_STATUSES)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.resolveForOrder("BEMVINDO10", userId));

        assertThat(ex.getMessage()).isEqualTo("Cupom válido só na primeira compra");
    }

    @Test
    void shouldTreatOnlyPaidShippedAndDeliveredAsPurchases() {
        assertThat(CouponService.PURCHASED_STATUSES)
                .containsExactlyInAnyOrder(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DELIVERED)
                .doesNotContain(OrderStatus.PENDING, OrderStatus.CANCELLED);
    }

    @Test
    void shouldAcceptFirstPurchaseCouponForCustomerWithOnlyPendingOrders() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = activeCoupon("BEMVINDO10");
        coupon.setFirstPurchaseOnly(true);
        when(orderRepository.existsByUserIdAndStatusIn(userId, CouponService.PURCHASED_STATUSES)).thenReturn(false);

        assertThat(couponService.resolveForOrder("BEMVINDO10", userId)).isSameAs(coupon);
    }

    @Test
    void shouldRejectCouponWhenTotalUsesReachedLimit() {
        Coupon coupon = activeCoupon("RELAMPAGO");
        coupon.setMaxUses(10);
        when(orderRepository.countByCouponIdAndStatusNot(coupon.getId(), OrderStatus.CANCELLED)).thenReturn(10L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.resolveForOrder("RELAMPAGO", UUID.randomUUID()));

        assertThat(ex.getMessage()).isEqualTo("Este cupom esgotou");
    }

    @Test
    void shouldIgnoreCancelledOrdersWhenCountingUses() {
        Coupon coupon = activeCoupon("RELAMPAGO");
        coupon.setMaxUses(10);
        when(orderRepository.countByCouponIdAndStatusNot(coupon.getId(), OrderStatus.CANCELLED)).thenReturn(9L);

        assertThat(couponService.resolveForOrder("RELAMPAGO", UUID.randomUUID())).isSameAs(coupon);
        verify(orderRepository).countByCouponIdAndStatusNot(coupon.getId(), OrderStatus.CANCELLED);
    }

    @Test
    void shouldRejectCouponAlreadyUsedByCustomer() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = activeCoupon("BEMVINDO10");
        coupon.setMaxUsesPerUser(1);
        when(orderRepository.countByCouponIdAndUserIdAndStatusNot(coupon.getId(), userId, OrderStatus.CANCELLED))
                .thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.resolveForOrder("BEMVINDO10", userId));

        assertThat(ex.getMessage()).isEqualTo("Você já usou este cupom");
    }

    @Test
    void shouldApplySameRulesOnCheckoutPreview() {
        UUID userId = UUID.randomUUID();
        Coupon coupon = buildCoupon(UUID.randomUUID(), "BEMVINDO10", "10", true);
        coupon.setFirstPurchaseOnly(true);
        when(couponRepository.findByCodeAndActiveTrue("BEMVINDO10")).thenReturn(Optional.of(coupon));
        when(orderRepository.existsByUserIdAndStatusIn(userId, CouponService.PURCHASED_STATUSES)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> couponService.validateForCheckout("bemvindo10", userId));

        assertThat(ex.getMessage()).isEqualTo("Cupom válido só na primeira compra");
    }


    // ---------- Cupom pessoal ----------

    @Test
    void shouldCreatePersonalSingleUseCouponWithReadableCode() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "  Ângela  Souza")));
        when(couponRepository.existsByCode(anyString())).thenReturn(false);

        CouponOutput output = couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "volta");

        assertThat(output.code()).matches("VOLTA-ANGELA-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{4}");
        assertThat(output.userId()).isEqualTo(userId);
        assertThat(output.maxUses()).isEqualTo(1);
        assertThat(output.maxUsesPerUser()).isEqualTo(1);
        assertThat(output.firstPurchaseOnly()).isFalse();
        assertThat(output.active()).isTrue();
        assertThat(output.expiresAt()).isEqualTo(OffsetDateTime.parse("2027-01-06T23:59:59-03:00"));
    }

    @Test
    void shouldRetryWhenGeneratedCodeAlreadyExists() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "Ana")));
        when(couponRepository.existsByCode(anyString())).thenReturn(true, true, false);

        CouponOutput output = couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "VOLTA");

        assertThat(output.code()).startsWith("VOLTA-ANA-");
        verify(couponRepository, times(3)).existsByCode(anyString());
        verify(couponRepository).save(any(Coupon.class));
    }

    @Test
    void shouldFailAfterMaxAttemptsOfCodeCollision() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "Ana")));
        when(couponRepository.existsByCode(anyString())).thenReturn(true);

        assertThrows(BusinessException.class,
                () -> couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "VOLTA"));

        verify(couponRepository, times(CouponService.MAX_CODE_ATTEMPTS)).existsByCode(anyString());
        verify(couponRepository, never()).save(any());
    }

    @Test
    void shouldFallbackToDefaultPrefixAndSkipEmptyName() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "   ")));
        when(couponRepository.existsByCode(anyString())).thenReturn(false);

        CouponOutput output = couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "%%");

        assertThat(output.code()).matches("CUPOM-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{4}");
    }

    @Test
    void shouldRejectPersonalCouponForMissingUser() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "VOLTA"));
        verify(couponRepository, never()).save(any());
    }


    // ---------- Cupons disponíveis e destaque ----------

    @Test
    void shouldSaveListedFlagFromInput() {
        when(couponRepository.existsByCode("BEMVINDO10")).thenReturn(false);

        CouponOutput output = couponService.create(new CouponInput("BEMVINDO10", new BigDecimal("10"), true,
                true, null, null, 1, null, true));

        assertThat(output.listed()).isTrue();
    }

    @Test
    void shouldListFirstPurchaseCouponForCustomerWhoNeverBought() {
        UUID userId = UUID.randomUUID();
        Coupon welcome = buildCoupon(UUID.randomUUID(), "BEMVINDO10", "10", true);
        welcome.setFirstPurchaseOnly(true);
        welcome.setListed(true);
        when(couponRepository.findAvailableCandidates(userId)).thenReturn(List.of(welcome));
        when(orderRepository.existsByUserIdAndStatusIn(userId, CouponService.PURCHASED_STATUSES)).thenReturn(false);

        List<AvailableCouponOutput> available = couponService.findAvailableFor(userId);

        assertThat(available).singleElement().satisfies(coupon -> {
            assertThat(coupon.code()).isEqualTo("BEMVINDO10");
            assertThat(coupon.discountPercent()).isEqualByComparingTo("10");
            assertThat(coupon.firstPurchaseOnly()).isTrue();
            assertThat(coupon.personal()).isFalse();
        });
    }

    @Test
    void shouldHideFirstPurchaseCouponFromCustomerWhoAlreadyBought() {
        UUID userId = UUID.randomUUID();
        Coupon welcome = buildCoupon(UUID.randomUUID(), "BEMVINDO10", "10", true);
        welcome.setFirstPurchaseOnly(true);
        welcome.setListed(true);
        when(couponRepository.findAvailableCandidates(userId)).thenReturn(List.of(welcome));
        when(orderRepository.existsByUserIdAndStatusIn(userId, CouponService.PURCHASED_STATUSES)).thenReturn(true);

        assertThat(couponService.findAvailableFor(userId)).isEmpty();
    }

    @Test
    void shouldHideExpiredExhaustedAndAlreadyUsedCoupons() {
        UUID userId = UUID.randomUUID();
        Coupon expired = buildCoupon(UUID.randomUUID(), "VENCIDO", "10", true);
        expired.setExpiresAt(OffsetDateTime.parse("2026-12-06T23:59:59-03:00"));
        Coupon exhausted = buildCoupon(UUID.randomUUID(), "ESGOTADO", "10", true);
        exhausted.setMaxUses(5);
        Coupon used = buildCoupon(UUID.randomUUID(), "USADO", "10", true);
        used.setMaxUsesPerUser(1);
        Coupon valid = buildCoupon(UUID.randomUUID(), "VALIDO", "5", true);
        when(couponRepository.findAvailableCandidates(userId)).thenReturn(List.of(expired, exhausted, used, valid));
        when(orderRepository.countByCouponIdAndStatusNot(exhausted.getId(), OrderStatus.CANCELLED)).thenReturn(5L);
        when(orderRepository.countByCouponIdAndUserIdAndStatusNot(used.getId(), userId, OrderStatus.CANCELLED))
                .thenReturn(1L);

        assertThat(couponService.findAvailableFor(userId))
                .extracting(AvailableCouponOutput::code)
                .containsExactly("VALIDO");
    }

    @Test
    void shouldListPersonalCouponOnlyForItsOwner() {
        UUID ownerId = UUID.randomUUID();
        Coupon personal = buildCoupon(UUID.randomUUID(), "VOLTA-ANA-7K2Q", "10", true);
        personal.setUser(buildUser(ownerId, "Ana"));
        UUID otherId = UUID.randomUUID();
        when(couponRepository.findAvailableCandidates(ownerId)).thenReturn(List.of(personal));
        when(couponRepository.findAvailableCandidates(otherId)).thenReturn(List.of(personal));

        assertThat(couponService.findAvailableFor(ownerId))
                .singleElement()
                .satisfies(coupon -> assertThat(coupon.personal()).isTrue());
        assertThat(couponService.findAvailableFor(otherId)).isEmpty();
    }

    @Test
    void shouldHighlightFirstValidFirstPurchaseCoupon() {
        Coupon expired = buildCoupon(UUID.randomUUID(), "VELHO15", "15", true);
        expired.setExpiresAt(OffsetDateTime.parse("2026-12-01T23:59:59-03:00"));
        Coupon exhausted = buildCoupon(UUID.randomUUID(), "LIMITADO12", "12", true);
        exhausted.setMaxUses(100);
        Coupon welcome = buildCoupon(UUID.randomUUID(), "BEMVINDO10", "10", true);
        when(couponRepository.findHighlightCandidates()).thenReturn(List.of(expired, exhausted, welcome));
        when(orderRepository.countByCouponIdAndStatusNot(exhausted.getId(), OrderStatus.CANCELLED)).thenReturn(100L);

        Optional<CouponHighlightOutput> highlight = couponService.findHighlight();

        assertThat(highlight).hasValueSatisfying(coupon -> {
            assertThat(coupon.code()).isEqualTo("BEMVINDO10");
            assertThat(coupon.discountPercent()).isEqualByComparingTo("10");
        });
    }

    @Test
    void shouldReturnEmptyHighlightWhenThereIsNoCandidate() {
        when(couponRepository.findHighlightCandidates()).thenReturn(List.of());

        assertThat(couponService.findHighlight()).isEmpty();
    }

    @Test
    void shouldNeverListPersonalCouponAsPublic() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.of(buildUser(userId, "Ana")));
        when(couponRepository.existsByCode(anyString())).thenReturn(false);

        CouponOutput output = couponService.createPersonalCoupon(userId, new BigDecimal("10"), 30, "VOLTA");

        assertThat(output.listed()).isFalse();
    }


    // ---------- Cálculo ----------

    @ParameterizedTest(name = "{0} com {1}% = {2}")
    @CsvSource({
            "150.00, 10, 15.00",
            "89.90,  10, 8.99",
            "89.90,  15, 13.49",
            "59.80,  12.5, 7.48",
            "0.10,   33.33, 0.03",
            "100.00, 90, 90.00"
    })
    void shouldCalculateDiscountRoundingHalfUp(String subtotal, String percent, String expected) {
        BigDecimal discount = couponService.calculateDiscount(new BigDecimal(subtotal), new BigDecimal(percent));

        assertThat(discount).isEqualByComparingTo(expected);
        assertThat(discount.scale()).isEqualTo(2);
    }
}
