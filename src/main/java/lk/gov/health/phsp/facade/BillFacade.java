/*
 * The MIT License
 *
 * Copyright 2019 Dr M H B Ariyaratne<buddhika.ari@gmail.com>.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package lk.gov.health.phsp.facade;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.ejb.Stateless;
import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.PersistenceContext;
import lk.gov.health.phsp.entity.Bill;
import lk.gov.health.phsp.entity.BillHistory;
import lk.gov.health.phsp.entity.BillNumberCounter;
import lk.gov.health.phsp.entity.DemoAccount;
import lk.gov.health.phsp.entity.FuelTransaction;
import lk.gov.health.phsp.entity.WebUser;
import lk.gov.health.phsp.enums.BillAcceptanceStatus;
import lk.gov.health.phsp.enums.SriLankaProvince;

/**
 *
 * @author Dr M H B Ariyaratne<buddhika.ari@gmail.com>
 */
@Stateless
public class BillFacade extends AbstractFacade<Bill> {

    @PersistenceContext(unitName = "hmisPU")
    private EntityManager em;

    @Override
    protected EntityManager getEntityManager() {
        return em;
    }

    public BillFacade() {
        super(Bill.class);
    }

    /**
     * Outcome of {@link #recalculateTotals}.
     */
    public enum TotalsRecalculation {
        /** The stored totals already matched the line items. */
        UNCHANGED,
        /** The stored totals were stale and have been corrected. */
        RECALCULATED,
        /**
         * The bill has a recorded total but no line items could be found - the
         * total was left as it is.
         */
        LINE_ITEMS_MISSING
    }

    /**
     * CPC pays for the total quantity cut (not rounded) to 2 decimal places,
     * e.g. 1.588 L becomes 1.58 L.
     */
    public static double truncateQuantity(BigDecimal quantity) {
        return quantity.setScale(2, RoundingMode.DOWN).doubleValue();
    }

    /**
     * The fuel transactions (line items) currently linked to a payment bill,
     * deleted ones included, read from the database.
     */
    public List<FuelTransaction> findTransactionsOfBill(Bill bill) {
        return em.createQuery("select ft from FuelTransaction ft where ft.paymentBill = :pb", FuelTransaction.class)
                .setParameter("pb", bill)
                .getResultList();
    }

    /**
     * Same as {@link #recalculateTotals(Bill, List, WebUser, String)}, with
     * the bill's line items read from the database.
     */
    public TotalsRecalculation recalculateTotals(Bill bill, WebUser changedBy, String changeReason) {
        if (bill == null || bill.getId() == null) {
            return TotalsRecalculation.UNCHANGED;
        }
        return recalculateTotals(bill, findTransactionsOfBill(bill), changedBy, changeReason);
    }

    /**
     * Recalculates a payment bill's totals from its line items (the fuel
     * transactions linked to it) and corrects the bill if they have drifted,
     * e.g. after a transaction's issued quantity was edited or a transaction
     * was deleted or restored. Deleted (retired) transactions do not count.
     * The quantity is cut to 2 decimal places and the value is quantity x the
     * bill's price per litre. Every correction is recorded in
     * {@link BillHistory}.
     *
     * Only the totals are written to the database (on a freshly read copy of
     * the bill), so other bill fields changed meanwhile are not overwritten.
     * The new totals (and version, if the caller's copy was current) are
     * copied to the given bill object so the caller's copy stays current.
     *
     * @param bill the bill to check/update
     * @param lineItems the transactions currently linked to that bill
     * @param changedBy the user whose action caused the recalculation
     * @param changeReason why the totals were recalculated, for the history
     */
    public TotalsRecalculation recalculateTotals(Bill bill, List<FuelTransaction> lineItems,
            WebUser changedBy, String changeReason) {
        if (bill == null || bill.getId() == null) {
            return TotalsRecalculation.UNCHANGED;
        }
        Bill managed = em.find(Bill.class, bill.getId());
        if (managed == null) {
            return TotalsRecalculation.UNCHANGED;
        }

        Double storedQty = managed.getTotalQty();

        // No line items at all, despite a non-zero recorded total, is not a normal edit/delete
        // drift - it means this bill's transactions could not be found (most likely they ended
        // up linked to a different bill). Don't silently zero out the recorded total.
        if ((lineItems == null || lineItems.isEmpty()) && storedQty != null && storedQty > 0.0001) {
            return TotalsRecalculation.LINE_ITEMS_MISSING;
        }

        BigDecimal rawQty = BigDecimal.ZERO;
        if (lineItems != null) {
            for (FuelTransaction ft : lineItems) {
                if (ft.isRetired()) {
                    continue;
                }
                if (ft.getIssuedQuantity() != null) {
                    rawQty = rawQty.add(BigDecimal.valueOf(ft.getIssuedQuantity()));
                }
            }
        }
        double recalculatedQty = truncateQuantity(rawQty);

        // Bills created before quantities were truncated hold the raw sum; treat that as up to date too
        boolean qtyChanged = storedQty == null
                || (Math.abs(storedQty - recalculatedQty) > 0.0001
                && Math.abs(storedQty - rawQty.doubleValue()) > 0.0001);

        if (!qtyChanged) {
            return TotalsRecalculation.UNCHANGED;
        }

        Double price = managed.getPricePerLiter();
        Double recalculatedValue = price != null ? recalculatedQty * price : null;

        BillHistory history = new BillHistory();
        history.setBill(managed);
        history.setPreviousTotalQty(storedQty);
        history.setNewTotalQty(recalculatedQty);
        history.setPreviousTotalValue(managed.getTotalValue());
        history.setNewTotalValue(recalculatedValue);
        history.setChangeReason(changeReason);
        history.setChangedBy(changedBy);
        history.setChangedAt(new Date());
        em.persist(history);

        Long versionBefore = managed.getVersion();
        managed.setTotalQty(recalculatedQty);
        managed.setTotalValue(recalculatedValue);
        em.flush();

        bill.setTotalQty(recalculatedQty);
        bill.setTotalValue(recalculatedValue);
        // Move the caller's copy to the new version only if it was current;
        // a copy that was already stale must still fail its next save
        if (Objects.equals(bill.getVersion(), versionBefore)) {
            bill.setVersion(managed.getVersion());
        }

        return TotalsRecalculation.RECALCULATED;
    }

    /**
     * Marks the bill accepted and gives it the next acceptance number for the
     * province, in one transaction: if saving the bill fails (e.g. someone else
     * changed it meanwhile) the counter increment is rolled back too, so no
     * number is used up.
     *
     * @return the saved (managed) bill
     */
    public Bill acceptWithNumber(Bill bill, SriLankaProvince province, WebUser acceptedBy, Date acceptedAt) {
        Bill managed = em.merge(bill);
        managed.setAcceptanceStatus(BillAcceptanceStatus.ACCEPTED);
        managed.setAcceptedBy(acceptedBy);
        managed.setAcceptedAt(acceptedAt);
        managed.setAcceptanceNumber(nextAcceptanceNumber(province));
        em.flush();
        return managed;
    }

    /**
     * One-time numbering of bills accepted before acceptance numbers existed,
     * in the order they were accepted. Safe to run repeatedly - only accepted
     * bills without a number are touched.
     *
     * @return how many bills were numbered
     */
    public int backfillAcceptanceNumbers() {
        List<Bill> bills = em.createQuery("select b from Bill b "
                + "where b.retired = false "
                + "and b.acceptanceStatus = :accepted "
                + "and b.acceptanceNumber is null "
                + "order by b.acceptedAt, b.id", Bill.class)
                .setParameter("accepted", BillAcceptanceStatus.ACCEPTED)
                .getResultList();
        int numbered = 0;
        for (Bill b : bills) {
            SriLankaProvince province = b.getToInstitution() == null ? null : b.getToInstitution().getSriLankaProvince();
            if (province == null) {
                Logger.getLogger(BillFacade.class.getName()).log(Level.WARNING,
                        "Accepted bill {0} not given an acceptance number - province of its fuel station is unknown", b.getId());
                continue;
            }
            b.setAcceptanceNumber(nextAcceptanceNumber(province));
            numbered++;
        }
        return numbered;
    }

    // Locks the province's counter row until the calling transaction ends, so
    // concurrent acceptances in the same province wait for each other and can
    // never get the same number.
    private String nextAcceptanceNumber(SriLankaProvince province) {
        String key = "CPC_BILL_ACCEPTANCE_" + province.getCode();
        BillNumberCounter counter = em.find(BillNumberCounter.class, key, LockModeType.PESSIMISTIC_WRITE);
        if (counter == null) {
            counter = new BillNumberCounter(key);
            em.persist(counter);
            em.flush();
        }
        counter.setLastNumber(counter.getLastNumber() + 1);
        // Write the increment now: a second locked find in the same transaction
        // (e.g. the backfill) re-reads the row and would otherwise lose it
        em.flush();
        return String.format("%s/%06d", province.getCode(), counter.getLastNumber());
    }

}
