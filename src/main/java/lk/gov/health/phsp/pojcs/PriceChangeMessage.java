package lk.gov.health.phsp.pojcs;

import java.io.Serializable;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import lk.gov.health.phsp.entity.FuelPrice;

/**
 * The fuel price change message shown on the Make Payment page
 * (requests/list_to_pay.xhtml) when a From Date..To Date range spans more
 * than one fuel price. It gives the price-change date(s), the prices, the
 * date ranges to use (by issued date) and the steps, in English, Sinhala and
 * Tamil. The page renders it with ui:repeat, so no HTML is built here.
 *
 * Source file is UTF-8 (project.build.sourceEncoding).
 */
public class PriceChangeMessage implements Serializable {

    /**
     * Looks up the fuel price in effect on a date (null if none).
     */
    public interface PriceLookup {

        FuelPrice priceEffectiveOn(Date date);
    }

    /**
     * A piece of text; bold pieces are the on-screen button names.
     */
    public static class TextPart implements Serializable {

        private final String text;
        private final boolean bold;

        public TextPart(String text, boolean bold) {
            this.text = text;
            this.bold = bold;
        }

        public String getText() {
            return text;
        }

        public boolean isBold() {
            return bold;
        }
    }

    /**
     * The message in one language: an intro paragraph, numbered periods and
     * the steps.
     */
    public static class LanguageBlock implements Serializable {

        private final String lang;
        private final String intro;
        private final List<String> periods = new ArrayList<>();
        private final List<TextPart> steps = new ArrayList<>();

        public LanguageBlock(String lang, String intro) {
            this.lang = lang;
            this.intro = intro;
        }

        public String getLang() {
            return lang;
        }

        public String getIntro() {
            return intro;
        }

        public List<String> getPeriods() {
            return periods;
        }

        public List<TextPart> getSteps() {
            return steps;
        }
    }

    private static class Period {

        Date from;
        Date to;
        Double price;
    }

    private static class Change {

        Date on;
        Double before;
        Double after;
    }

    private final List<LanguageBlock> blocks = new ArrayList<>();

    private PriceChangeMessage() {
    }

    public List<LanguageBlock> getBlocks() {
        return blocks;
    }

    /**
     * Builds the message for the range from..to (inclusive, by date). The
     * range is split at each price's effectiveFrom that falls after the first
     * day and on or before the last day. Returns null if the range has only
     * one price period (or the dates are missing).
     *
     * @param from first day of the range
     * @param to last day of the range
     * @param prices all fuel prices, ordered by effectiveFrom
     * @param lookup the price in effect on a date
     */
    public static PriceChangeMessage build(Date from, Date to, List<FuelPrice> prices, PriceLookup lookup) {
        if (from == null || to == null || prices == null || lookup == null) {
            return null;
        }
        Date start = dateOnly(from);
        Date end = dateOnly(to);
        if (end.before(start)) {
            return null;
        }

        List<Date> changeDates = new ArrayList<>();
        for (FuelPrice fp : prices) {
            if (fp == null || fp.getEffectiveFrom() == null) {
                continue;
            }
            Date ef = dateOnly(fp.getEffectiveFrom());
            if (ef.after(start) && !ef.after(end) && !changeDates.contains(ef)) {
                changeDates.add(ef);
            }
        }
        if (changeDates.isEmpty()) {
            return null;
        }
        changeDates.sort(null);

        List<Change> changes = new ArrayList<>();
        List<Period> periods = new ArrayList<>();
        Date cur = start;
        for (Date cd : changeDates) {
            Period p = new Period();
            p.from = cur;
            p.to = addDays(cd, -1);
            p.price = priceOf(lookup.priceEffectiveOn(cur));
            periods.add(p);

            Change c = new Change();
            c.on = cd;
            c.before = priceOf(lookup.priceEffectiveOn(addDays(cd, -1)));
            c.after = priceOf(lookup.priceEffectiveOn(cd));
            changes.add(c);

            cur = cd;
        }
        Period last = new Period();
        last.from = cur;
        last.to = end;
        last.price = priceOf(lookup.priceEffectiveOn(cur));
        periods.add(last);

        PriceChangeMessage m = new PriceChangeMessage();
        m.blocks.add(english(changes, periods));
        m.blocks.add(sinhala(changes, periods));
        m.blocks.add(tamil(changes, periods));
        return m;
    }

    // ---- English ----
    private static LanguageBlock english(List<Change> changes, List<Period> periods) {
        StringBuilder intro = new StringBuilder();
        for (Change c : changes) {
            List<String> clauses = new ArrayList<>();
            if (c.before != null) {
                clauses.add("Rs. " + money(c.before) + " per litre before that date");
            }
            if (c.after != null) {
                clauses.add("Rs. " + money(c.after) + " per litre from that date");
            }
            intro.append("The fuel price changed on ").append(ymd(c.on));
            appendClauses(intro, clauses);
            intro.append(' ');
        }
        intro.append("One payment request can have only one price, so make a separate payment request for each period, by issued date:");
        LanguageBlock b = new LanguageBlock("en", intro.toString());
        for (Period p : periods) {
            b.periods.add("From " + ymd(p.from) + " to " + ymd(p.to)
                    + (p.price == null ? "" : " (Rs. " + money(p.price) + ")"));
        }
        b.steps.add(new TextPart("For each period: enter the From Date and To Date, click ", false));
        b.steps.add(new TextPart("List Requests", true));
        b.steps.add(new TextPart(", select the requests, and click ", false));
        b.steps.add(new TextPart("Make Payment Request", true));
        b.steps.add(new TextPart(".", false));
        return b;
    }

    // ---- Sinhala ----
    private static LanguageBlock sinhala(List<Change> changes, List<Period> periods) {
        StringBuilder intro = new StringBuilder();
        for (Change c : changes) {
            List<String> clauses = new ArrayList<>();
            if (c.before != null) {
                clauses.add("එදිනට පෙර ලීටරයක් රු. " + money(c.before));
            }
            if (c.after != null) {
                clauses.add("එදින සිට ලීටරයක් රු. " + money(c.after));
            }
            intro.append("ඉන්ධන මිල ").append(ymd(c.on)).append(" දින වෙනස් විය");
            appendClauses(intro, clauses);
            intro.append(' ');
        }
        intro.append("එක් ගෙවීම් ඉල්ලීමකට එක් මිලක් පමණක් තිබිය හැකි බැවින්, නිකුත් කළ දිනය අනුව එක් එක් කාල පරිච්ඡේදයට වෙනම ගෙවීම් ඉල්ලීමක් කරන්න:");
        LanguageBlock b = new LanguageBlock("si", intro.toString());
        for (Period p : periods) {
            b.periods.add(ymd(p.from) + " සිට " + ymd(p.to) + " දක්වා"
                    + (p.price == null ? "" : " (රු. " + money(p.price) + ")"));
        }
        b.steps.add(new TextPart("එක් එක් කාල පරිච්ඡේදය සඳහා: From Date සහ To Date ඇතුළත් කර, ", false));
        b.steps.add(new TextPart("List Requests", true));
        b.steps.add(new TextPart(" ඔබා, ඉල්ලීම් තෝරා, ", false));
        b.steps.add(new TextPart("Make Payment Request", true));
        b.steps.add(new TextPart(" ඔබන්න.", false));
        return b;
    }

    // ---- Tamil ----
    private static LanguageBlock tamil(List<Change> changes, List<Period> periods) {
        StringBuilder intro = new StringBuilder();
        for (Change c : changes) {
            List<String> clauses = new ArrayList<>();
            if (c.before != null) {
                clauses.add("அந்தத் தேதிக்கு முன் லீட்டருக்கு ரூ. " + money(c.before));
            }
            if (c.after != null) {
                clauses.add("அந்தத் தேதி முதல் லீட்டருக்கு ரூ. " + money(c.after));
            }
            intro.append("எரிபொருள் விலை ").append(ymd(c.on)).append(" அன்று மாறியது");
            appendClauses(intro, clauses);
            intro.append(' ');
        }
        intro.append("ஒரு கட்டணக் கோரிக்கையில் ஒரே விலை மட்டுமே இருக்க முடியும் என்பதால், வழங்கப்பட்ட தேதியின்படி ஒவ்வொரு காலப்பகுதிக்கும் தனித்தனி கட்டணக் கோரிக்கையைச் செய்யவும்:");
        LanguageBlock b = new LanguageBlock("ta", intro.toString());
        for (Period p : periods) {
            b.periods.add(ymd(p.from) + " முதல் " + ymd(p.to) + " வரை"
                    + (p.price == null ? "" : " (ரூ. " + money(p.price) + ")"));
        }
        b.steps.add(new TextPart("ஒவ்வொரு காலப்பகுதிக்கும்: From Date, To Date ஐ உள்ளிட்டு, ", false));
        b.steps.add(new TextPart("List Requests", true));
        b.steps.add(new TextPart(" ஐ அழுத்தி, கோரிக்கைகளைத் தேர்ந்தெடுத்து, ", false));
        b.steps.add(new TextPart("Make Payment Request", true));
        b.steps.add(new TextPart(" ஐ அழுத்தவும்.", false));
        return b;
    }

    // ---- helpers ----
    /**
     * Appends ": clause1, clause2." or just "." when no price is known.
     */
    private static void appendClauses(StringBuilder sb, List<String> clauses) {
        if (clauses.isEmpty()) {
            sb.append('.');
            return;
        }
        sb.append(": ").append(String.join(", ", clauses)).append('.');
    }

    private static Double priceOf(FuelPrice fp) {
        return fp == null ? null : fp.getPricePerLiter();
    }

    private static String money(Double d) {
        DecimalFormat df = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(d);
    }

    private static String ymd(Date d) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
    }

    private static Date dateOnly(Date d) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    private static Date addDays(Date d, int days) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        c.add(Calendar.DATE, days);
        return c.getTime();
    }
}
