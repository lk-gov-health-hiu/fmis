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

import java.util.List;
import javax.ejb.Stateless;
import javax.persistence.EntityManager;
import javax.persistence.FlushModeType;
import javax.persistence.PersistenceContext;
import lk.gov.health.phsp.entity.Institution;
import lk.gov.health.phsp.enums.InstitutionType;

/**
 *
 * @author Dr M H B Ariyaratne<buddhika.ari@gmail.com>
 */
@Stateless
public class InstitutionFacade extends AbstractFacade<Institution> {

    @PersistenceContext(unitName = "hmisPU")
    private EntityManager em;

    
    @Override
    protected EntityManager getEntityManager() {
        return em;
    }

    public InstitutionFacade() {
        super(Institution.class);
    }

    /**
     * The name, code (dealer number) and type of a saved institution must never
     * change: past transactions and bills show the current values, so changing
     * them moves the history to another institution. New values are replaced
     * with the stored ones. A value that was never set can still be filled in.
     */
    @Override
    public void edit(Institution institution) {
        keepStoredIdentity(institution);
        super.edit(institution);
    }

    private void keepStoredIdentity(Institution institution) {
        if (institution == null || institution.getId() == null) {
            return;
        }
        List<Object[]> rows = em.createQuery("select i.name, i.code, i.institutionType from Institution i where i.id=:id", Object[].class)
                .setParameter("id", institution.getId())
                .setFlushMode(FlushModeType.COMMIT)
                .getResultList();
        if (rows.isEmpty()) {
            return;
        }
        String storedName = (String) rows.get(0)[0];
        String storedCode = (String) rows.get(0)[1];
        InstitutionType storedType = (InstitutionType) rows.get(0)[2];
        if (storedName != null && !storedName.trim().isEmpty()) {
            institution.setName(storedName);
        }
        if (storedCode != null && !storedCode.trim().isEmpty()) {
            institution.setCode(storedCode);
        }
        if (storedType != null) {
            institution.setInstitutionType(storedType);
        }
    }
    
}
