package com.stayeasy.facturation.config;

import com.stayeasy.facturation.entity.PromoCode;
import com.stayeasy.facturation.repository.PromoCodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Codes gagnés à la « Roue des escapades » du site : créés une seule fois, le propriétaire peut ensuite les désactiver. */
@Component
public class WheelPromoCodes implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WheelPromoCodes.class);

    private final PromoCodeRepository repository;

    public WheelPromoCodes(PromoCodeRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (int percent : new int[]{10, 15, 20}) {
            String code = "ESCAPE" + percent;
            if (repository.existsByCode(code)) continue;
            PromoCode promo = new PromoCode();
            promo.setCode(code);
            promo.setDiscountPercent(BigDecimal.valueOf(percent));
            promo.setEndDate(LocalDate.of(2099, 12, 31));
            promo.setCreatedBy("roue-des-escapades");
            repository.save(promo);
            log.info("Code promo de la roue créé : {}", code);
        }
    }
}
