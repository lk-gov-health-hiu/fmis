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

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.ejb.Stateless;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.TemporalType;
import lk.gov.health.phsp.entity.FuelTransaction;
import lk.gov.health.phsp.entity.Institution;

/**
 *
 * @author Dr M H B Ariyaratne<buddhika.ari@gmail.com>
 */
@Stateless
public class FuelTransactionFacade extends AbstractFacade<FuelTransaction> {

    @PersistenceContext(unitName = "hmisPU")
    private EntityManager em;

    @Override
    protected EntityManager getEntityManager() {
        return em;
    }

    public FuelTransactionFacade() {
        super(FuelTransaction.class);
    }

    /**
     * Number of days, on either side of the new request's requested date, in
     * which a request reference number must not be reused by the same
     * institution.
     */
    public static final int DUPLICATE_REFERENCE_WINDOW_DAYS = 60;

    /**
     * Normalises a request reference number for duplicate comparison: removes
     * all whitespace (spaces, tabs, non-breaking spaces and other Unicode
     * spaces) and upper-cases it. Returns an empty string for null.
     */
    public static String normaliseRequestReferenceNumber(String referenceNumber) {
        if (referenceNumber == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(referenceNumber.length());
        for (int i = 0; i < referenceNumber.length(); i++) {
            char c = referenceNumber.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString().toUpperCase();
    }

    /**
     * User-facing message for a duplicate request reference number. Names the
     * date and vehicle of the earlier request, so the user can find it.
     */
    public static String buildDuplicateReferenceMessage(String referenceNumber, FuelTransaction duplicate) {
        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy");
        String requestedDateStr = duplicate.getRequestedDate() != null ? sdf.format(duplicate.getRequestedDate()) : "unknown date";
        String vehicleStr = duplicate.getVehicle() != null ? duplicate.getVehicle().getVehicleNumber() : "unknown vehicle";
        return "Reference number '" + referenceNumber + "' was already used on " + requestedDateStr
                + " for vehicle " + vehicleStr + ". Please use a different reference number.";
    }

    /**
     * Returns an active (not retired) fuel transaction of the given institution
     * whose request reference number matches the given one, ignoring
     * whitespace and case, and whose requested date is within
     * {@link #DUPLICATE_REFERENCE_WINDOW_DAYS} days either side of the
     * reference date. Returns null when the reference number is free to use.
     * When several match, the one with the latest requested date is returned.
     *
     * The candidates are loaded by institution and date window only (id and
     * reference number), and the normalised comparison is done in Java, so it
     * does not depend on database functions or column collation.
     */
    public FuelTransaction findDuplicateRequestReference(String referenceNumber, Institution institution, Date referenceDate) {
        String normalisedInput = normaliseRequestReferenceNumber(referenceNumber);
        if (normalisedInput.isEmpty() || institution == null) {
            return null;
        }

        Date basisDate = (referenceDate != null) ? referenceDate : new Date();
        Calendar cal = Calendar.getInstance();
        cal.setTime(basisDate);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, -DUPLICATE_REFERENCE_WINDOW_DAYS);
        Date windowStart = cal.getTime();
        cal.add(Calendar.DAY_OF_MONTH, 2 * DUPLICATE_REFERENCE_WINDOW_DAYS);
        Date windowEnd = cal.getTime();

        String jpql = "SELECT ft.id, ft.requestReferenceNumber FROM FuelTransaction ft "
                + "WHERE ft.fromInstitution = :institution "
                + "AND ft.requestReferenceNumber IS NOT NULL "
                + "AND ft.requestedDate >= :windowStart "
                + "AND ft.requestedDate <= :windowEnd "
                + "AND ft.retired = false "
                + "ORDER BY ft.requestedDate DESC, ft.id DESC";

        Map<String, Object> params = new HashMap<>();
        params.put("institution", institution);
        params.put("windowStart", windowStart);
        params.put("windowEnd", windowEnd);

        List<Object[]> rows = findObjectsArrayByJpql(jpql, params, TemporalType.DATE);
        if (rows == null) {
            return null;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            String stored = (row[1] instanceof String) ? (String) row[1] : null;
            if (normalisedInput.equals(normaliseRequestReferenceNumber(stored))) {
                return find(row[0]);
            }
        }
        return null;
    }

}
