package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.coupon.Coupon;
import com.eduardo.ecomerce.domain.coupon.CouponRepository;
import com.eduardo.ecomerce.domain.coupon.CouponUsage;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.coupon.CouponInput;
import com.eduardo.ecomerce.dto.output.coupon.AvailableCouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponHighlightOutput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.coupon.CouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponValidationOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponService {

    static final ZoneId STORE_ZONE = ZoneId.of("America/Sao_Paulo");
    static final LocalTime END_OF_DAY = LocalTime.of(23, 59, 59);
    static final Set<OrderStatus> PURCHASED_STATUSES = Set.of(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DELIVERED);
    static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_SUFFIX_LENGTH = 4;
    static final int MAX_CODE_ATTEMPTS = 5;
    private static final int MAX_NAME_LENGTH = 10;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CouponRepository couponRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final Clock clock;


    @Transactional
    public CouponOutput create(CouponInput input) {
        String code = normalizeCode(input.code());

        if (couponRepository.existsByCode(code)) {
            throw new BusinessException("Já existe um cupom com o código " + code);
        }

        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setActive(input.active() == null || input.active());
        applyRules(coupon, input);

        couponRepository.save(coupon);
        log.info("Cupom criado — code: {}, desconto: {}%, primeira compra: {}, pessoal: {}, validade: {}",
                code, coupon.getDiscountPercent(), coupon.getFirstPurchaseOnly(), coupon.isPersonal(), coupon.getExpiresAt());
        return toOutput(coupon, 0);
    }

    @Transactional
    public CouponOutput update(UUID id, CouponInput input) {
        Coupon coupon = findEntityById(id);
        String code = normalizeCode(input.code());

        if (couponRepository.existsByCodeAndIdNot(code, id)) {
            throw new BusinessException("Já existe um cupom com o código " + code);
        }

        coupon.setCode(code);
        if (input.active() != null) {
            coupon.setActive(input.active());
        }
        applyRules(coupon, input);

        couponRepository.save(coupon);
        log.info("Cupom atualizado — id: {}, code: {}, desconto: {}%, ativo: {}",
                id, code, coupon.getDiscountPercent(), coupon.getActive());
        return toOutput(coupon, countUses(coupon));
    }

    @Transactional(readOnly = true)
    public PageResponse<CouponOutput> findAll(Pageable pageable) {
        Page<Coupon> page = couponRepository.findAllByOrderByCreatedAtDesc(pageable);
        List<UUID> ids = page.getContent().stream().map(Coupon::getId).toList();

        Map<UUID, Long> uses = ids.isEmpty()
                ? Map.of()
                : couponRepository.countUsesByCouponIds(ids).stream()
                        .collect(Collectors.toMap(CouponUsage::getCouponId, CouponUsage::getUses));

        return PageResponse.from(page.map(coupon -> toOutput(coupon, uses.getOrDefault(coupon.getId(), 0L))));
    }

    @Transactional(readOnly = true)
    public CouponOutput findById(UUID id) {
        Coupon coupon = findEntityById(id);
        return toOutput(coupon, countUses(coupon));
    }

    @Transactional
    public void deactivate(UUID id) {
        Coupon coupon = findEntityById(id);
        coupon.setActive(false);
        couponRepository.save(coupon);
        log.info("Cupom desativado — id: {}, code: {}", id, coupon.getCode());
    }


    @Transactional(readOnly = true)
    public CouponValidationOutput validateForCheckout(String rawCode, UUID userId) {
        String code = requireCode(rawCode);
        Coupon coupon = couponRepository.findByCodeAndActiveTrue(code)
                .orElseThrow(() -> new BusinessException("Cupom inválido"));

        checkEligibility(coupon, userId);
        return new CouponValidationOutput(
                coupon.getCode(),
                coupon.getDiscountPercent(),
                Boolean.TRUE.equals(coupon.getFirstPurchaseOnly()),
                coupon.getExpiresAt()
        );
    }


    public Coupon resolveForOrder(String rawCode, UUID userId) {
        String code = requireCode(rawCode);
        Coupon coupon = couponRepository.findActiveByCodeForUpdate(code)
                .orElseThrow(() -> new BusinessException("Cupom inválido"));

        checkEligibility(coupon, userId);
        return coupon;
    }

    /** Cupons que o cliente logado pode usar agora, já filtrados pelas mesmas regras do checkout. */
    @Transactional(readOnly = true)
    public List<AvailableCouponOutput> findAvailableFor(UUID userId) {
        return couponRepository.findAvailableCandidates(userId).stream()
                .filter(coupon -> eligibilityError(coupon, userId).isEmpty())
                .map(coupon -> new AvailableCouponOutput(
                        coupon.getCode(),
                        coupon.getDiscountPercent(),
                        Boolean.TRUE.equals(coupon.getFirstPurchaseOnly()),
                        coupon.isPersonal(),
                        coupon.getExpiresAt()
                ))
                .toList();
    }

    /** Cupom público de primeira compra para os banners do site. Vazio quando não há nenhum em vigor. */
    @Transactional(readOnly = true)
    public Optional<CouponHighlightOutput> findHighlight() {
        Instant now = clock.instant();
        return couponRepository.findHighlightCandidates().stream()
                .filter(coupon -> !coupon.isExpired(now))
                .filter(coupon -> coupon.getMaxUses() == null || countUses(coupon) < coupon.getMaxUses())
                .findFirst()
                .map(coupon -> new CouponHighlightOutput(
                        coupon.getCode(),
                        coupon.getDiscountPercent(),
                        coupon.getExpiresAt()
                ));
    }

    @Transactional
    public CouponOutput createPersonalCoupon(UUID userId, BigDecimal discountPercent, int validDays, String prefix) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));

        String code = generateUniqueCode(prefix, user.getName());

        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setDiscountPercent(discountPercent);
        coupon.setActive(true);
        coupon.setFirstPurchaseOnly(false);
        coupon.setListed(false);
        coupon.setUser(user);
        coupon.setMaxUses(1);
        coupon.setMaxUsesPerUser(1);
        coupon.setExpiresAt(endOfDay(today().plusDays(validDays)));

        couponRepository.save(coupon);
        log.info("Cupom pessoal criado — code: {}, userId: {}, desconto: {}%, validade: {}",
                code, userId, discountPercent, coupon.getExpiresAt());
        return toOutput(coupon, 0);
    }


    public BigDecimal calculateDiscount(BigDecimal subtotal, BigDecimal discountPercent) {
        BigDecimal discount = subtotal
                .multiply(discountPercent)
                .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);

        return discount.min(subtotal);
    }


    private void checkEligibility(Coupon coupon, UUID userId) {
        Optional<String> error = eligibilityError(coupon, userId);
        if (error.isPresent()) {
            throw new BusinessException(error.get());
        }
    }

    /** Regra única de elegibilidade: o checkout lança o motivo como erro, a lista de disponíveis só filtra. */
    private Optional<String> eligibilityError(Coupon coupon, UUID userId) {
        if (coupon.isExpired(clock.instant())) {
            return Optional.of("Este cupom expirou");
        }

        if (coupon.isPersonal() && !coupon.getUser().getId().equals(userId)) {
            return Optional.of("Este cupom não é válido para sua conta");
        }

        if (Boolean.TRUE.equals(coupon.getFirstPurchaseOnly())
                && orderRepository.existsByUserIdAndStatusIn(userId, PURCHASED_STATUSES)) {
            return Optional.of("Cupom válido só na primeira compra");
        }

        if (coupon.getMaxUses() != null
                && orderRepository.countByCouponIdAndStatusNot(coupon.getId(), OrderStatus.CANCELLED) >= coupon.getMaxUses()) {
            return Optional.of("Este cupom esgotou");
        }

        if (coupon.getMaxUsesPerUser() != null
                && orderRepository.countByCouponIdAndUserIdAndStatusNot(coupon.getId(), userId, OrderStatus.CANCELLED)
                >= coupon.getMaxUsesPerUser()) {
            return Optional.of("Você já usou este cupom");
        }

        return Optional.empty();
    }

    private void applyRules(Coupon coupon, CouponInput input) {
        coupon.setDiscountPercent(input.discountPercent());
        coupon.setFirstPurchaseOnly(Boolean.TRUE.equals(input.firstPurchaseOnly()));
        coupon.setListed(Boolean.TRUE.equals(input.listed()));
        coupon.setMaxUses(input.maxUses());
        coupon.setMaxUsesPerUser(input.maxUsesPerUser());
        coupon.setUser(input.userId() == null ? null : userRepository.findById(input.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado")));

        if (input.expiresOn() == null) {
            coupon.setExpiresAt(null);
        } else {
            if (input.expiresOn().isBefore(today())) {
                throw new BusinessException("A validade do cupom não pode ser uma data passada");
            }
            coupon.setExpiresAt(endOfDay(input.expiresOn()));
        }
    }

    private String generateUniqueCode(String prefix, String userName) {
        String base = sanitize(prefix, 15);
        if (base.isEmpty()) {
            base = "CUPOM";
        }
        String name = firstName(userName);
        if (!name.isEmpty()) {
            base = base + "-" + name;
        }

        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            String code = base + "-" + randomSuffix();
            if (!couponRepository.existsByCode(code)) {
                return code;
            }
        }
        throw new BusinessException("Não foi possível gerar um código de cupom único");
    }

    private String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "";
        }
        return sanitize(fullName.trim().split("\\s+")[0], MAX_NAME_LENGTH);
    }

    private String sanitize(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String clean = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]", "");
        return clean.length() > maxLength ? clean.substring(0, maxLength) : clean;
    }

    private String randomSuffix() {
        StringBuilder suffix = new StringBuilder(CODE_SUFFIX_LENGTH);
        for (int i = 0; i < CODE_SUFFIX_LENGTH; i++) {
            suffix.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return suffix.toString();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(STORE_ZONE));
    }

    private OffsetDateTime endOfDay(LocalDate date) {
        return date.atTime(END_OF_DAY).atZone(STORE_ZONE).toOffsetDateTime();
    }

    private long countUses(Coupon coupon) {
        return orderRepository.countByCouponIdAndStatusNot(coupon.getId(), OrderStatus.CANCELLED);
    }

    private String requireCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new BusinessException("Informe o código do cupom");
        }
        return normalizeCode(rawCode);
    }

    private Coupon findEntityById(UUID id) {
        return couponRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cupom não encontrado"));
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private CouponOutput toOutput(Coupon coupon, long usesCount) {
        return new CouponOutput(
                coupon.getId(),
                coupon.getCode(),
                coupon.getDiscountPercent(),
                coupon.getActive(),
                coupon.getFirstPurchaseOnly(),
                coupon.getUser() == null ? null : coupon.getUser().getId(),
                coupon.getMaxUses(),
                coupon.getMaxUsesPerUser(),
                coupon.getExpiresAt(),
                coupon.getListed(),
                usesCount,
                coupon.getCreatedAt()
        );
    }
}
