package com.stayeasy.facturation.service;

import com.stayeasy.facturation.entity.InvoiceSequence;
import com.stayeasy.facturation.repository.InvoiceSequenceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Year;

/** Génère des numéros de facture séquentiels par année au format INV-ANNEE-0001. */
@Service
public class InvoiceNumberGenerator {

    private final InvoiceSequenceRepository sequenceRepository;

    public InvoiceNumberGenerator(InvoiceSequenceRepository sequenceRepository) {
        this.sequenceRepository = sequenceRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public synchronized String nextNumber() {
        int year = Year.now().getValue();
        InvoiceSequence seq = sequenceRepository.findByYearForUpdate(year)
                .orElseGet(() -> createSequence(year));
        long current = seq.getNextValue();
        seq.setNextValue(current + 1);
        sequenceRepository.save(seq);
        return String.format("INV-%d-%04d", year, current);
    }

    private InvoiceSequence createSequence(int year) {
        try {
            return sequenceRepository.saveAndFlush(new InvoiceSequence(year, 1L));
        } catch (DataIntegrityViolationException e) {
            return sequenceRepository.findByYearForUpdate(year).orElseThrow();
        }
    }
}
