package com.iodev.practicum.service;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Batch 35: ang mga patakaran ng company import (walang database dito). Pareho ito ng frontend/src/lib/companyImport.ts;
 * iisang listahan ng kaso ang sinusubok sa dalawa (src/test/resources/company-import-cases.json), kaya hindi sila
 * magkakaiba nang tahimik. Hindi pinagkakatiwalaan ng server ang status na galing sa browser: tinatawag ulit ito sa commit.
 *
 * Paglilinis: trim, iisang espasyo, gitling (en/em dash) → "-", tinatanggal ang separator sa dulo ("ABC /" → "ABC").
 * Hindi binabago ang malaki/maliit na titik at hindi itinatama ang baybay.
 */
public final class CompanyImportRules {

    private CompanyImportRules() {}

    public static final long MAX_BYTES = 2L * 1024 * 1024;
    public static final int MAX_ROWS = 500;
    public static final int MAX_COLS = 30;
    public static final int MAX_CELL = 255;
    public static final int CHUNK = 50;
    public static final int SLOTS_MAX = 500;

    public static final String READY = "READY";
    public static final String ATTENTION = "ATTENTION";
    public static final String DUPLICATE = "DUPLICATE";

    /** Mga field ng isang row, sa ayos ng template */
    public static final List<String> FIELDS = List.of("name", "address", "supervisorName", "supervisorPosition",
            "contactNumber", "nature", "slots", "supervisorContact", "supervisorEmail");
    public static final Set<String> REQUIRED = Set.of("name", "address");

    public static final List<String> TEMPLATE_HEADERS = List.of("Name of HTE/ Industry Partner", "Address/Location",
            "Contact Person", "Position", "Company contact number", "Nature", "Slots", "Supervisor contact number",
            "Supervisor email");
    /** Gawa-gawang halimbawa (walang totoong tao o company) */
    public static final List<String> TEMPLATE_SAMPLE = List.of("Sample Trading Corp.", "1 Sample St., Poblacion, Sample City",
            "Juan Dela Cruz", "HR Manager", "(075) 000 0000", "Business", "3", "0917 000 0000", "juan@example.com");

    /** Ang halimbawang row ng template (pangalan at address), kahit iba ang laki ng titik o espasyo */
    public static boolean isTemplateSample(String name, String address) {
        return exactKey(name).equals(exactKey(TEMPLATE_SAMPLE.get(0))) && exactKey(address).equals(exactKey(TEMPLATE_SAMPLE.get(1)));
    }

    private static final Map<String, String> SYNONYMS = new HashMap<>();
    private static final Set<String> IGNORED = Set.of("", "no", "row", "count", "nr", "number");

    static {
        syn("name", "Name of HTE/ Industry Partner", "Name of HTE", "HTE", "Name of HTE / Industry Partner",
                "Host training establishment", "Industry partner", "Company", "Company name", "Name of company", "Name");
        syn("address", "Address/Location", "Address", "Location", "Company address");
        syn("supervisorName", "Contact Person", "Immediate supervisor", "Supervisor", "Supervisor name",
                "Name of contact person");
        syn("supervisorPosition", "Position", "Designation", "Supervisor position");
        syn("contactNumber", "Company contact number", "Contact number", "Contact no", "Contact no.", "Telephone",
                "Tel no", "Tel. no.", "Phone");
        syn("nature", "Nature", "Nature of business");
        syn("slots", "Slots", "No of slots", "No. of slots", "Number of slots");
        syn("supervisorContact", "Supervisor contact number", "Supervisor contact", "Supervisor contact no");
        syn("supervisorEmail", "Supervisor email", "Email", "Email address");
    }

    private static void syn(String field, String... names) {
        for (String n : names) SYNONYMS.put(headerKey(n), field);
    }

    /** "Name of HTE/ Industry Partner" → "nameofhteindustrypartner" */
    public static String headerKey(String h) {
        return h == null ? "" : h.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    public static String fieldOf(String header) {
        return SYNONYMS.get(headerKey(header));
    }

    public static boolean ignoredHeader(String header) {
        String k = headerKey(header);
        return IGNORED.contains(k) || k.matches("no\\d*|#");
    }

    // ---------------------------------------------------------------- paglilinis

    private static final Pattern DASH = Pattern.compile("(\\s*)[\\u2010\\u2011\\u2012\\u2013\\u2014\\u2015\\u2212](\\s*)");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final String TRAILING = "/,;:-|";
    private static final Set<String> BLANKISH = Set.of("n/a", "na", "n.a.", "n.a", "none", "tba", "tbd", "nil");

    /** Nilinis na cell (hindi null) */
    public static String clean(String v) {
        if (v == null) return "";
        String s = v.replace('\u00A0', ' ').replace('\u2007', ' ').replace('\u202F', ' ').replace("\uFEFF", "");
        Matcher m = DASH.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, m.group(1).isEmpty() && m.group(2).isEmpty() ? "-" : " - ");
        }
        m.appendTail(sb);
        s = SPACES.matcher(sb.toString()).replaceAll(" ").trim();
        while (!s.isEmpty() && TRAILING.indexOf(s.charAt(s.length() - 1)) >= 0) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s;
    }

    /** Nilinis, at "" kapag N/A, none, TBA at iba pang ibig sabihin ay walang laman */
    public static String value(String v) {
        String s = clean(v);
        return BLANKISH.contains(s.toLowerCase(Locale.ROOT)) ? "" : s;
    }

    /** Walang tuldik: "PARAÑAQUE" → "PARANAQUE" */
    public static String fold(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** Susi ng duplicate: walang tuldik, CompanyMatch.normalize (lowercase, walang Inc/Corp/Co/The/Of…) */
    public static String key(String name) {
        return CompanyMatch.normalize(fold(name));
    }

    /** Ang "parehong pangalan" ng database (lower(name) = lower(:name), 0900_ai_ci): case at tuldik ay hindi binibilang */
    public static String exactKey(String name) {
        return SPACES.matcher(fold(name).toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    // ---------------------------------------------------------------- pagsusuri ng row

    /** Isang row gaya ng ipinapadala ng browser; ang slots ay teksto para maipakita ang maling halaga */
    public record Row(Integer line, String name, String address, String supervisorName, String supervisorPosition,
                      String contactNumber, Long natureId, String natureText, String natureOther, String slots,
                      String supervisorContact, String supervisorEmail, Boolean keepName, Boolean keepSupervisor,
                      Boolean allowSimilar) {}

    public record Existing(Long id, String name, boolean archived) {}

    public record Nature(Long id, String name) {}

    public record Message(String field, String code, String text) {}

    public record Checked(int line, String status, List<Message> messages) {
        public String firstText() {
            return messages.isEmpty() ? null : messages.get(0).text();
        }
    }

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern SLOTS = Pattern.compile("^\\d{1,3}$");
    private static final Pattern TWO_COMPANIES = Pattern.compile("\\S\\s+/\\s+\\S");
    private static final Pattern WORDS = Pattern.compile("[^a-z]+");

    /** Mga salitang tumutukoy sa opisina o posisyon, hindi sa tao */
    static final Set<String> OFFICE = Set.of("office", "offices", "department", "dept", "hr", "hrd", "hrmo", "human",
            "resource", "resources", "personnel", "admin", "administration", "administrative", "management",
            "secretariat", "secretary", "section", "division", "unit", "head", "manager", "owner", "proprietor",
            "incharge", "oic", "staff", "officer", "mayor", "principal", "president", "director", "administrator",
            "supervisor", "chief", "general", "branch", "store", "frontdesk", "front", "desk", "reception",
            "receptionist", "hiring", "recruitment", "team");
    private static final Set<String> FILLER = Set.of("the", "of", "and", "in", "charge", "a", "s");

    /** "HR Department", "The Manager", "Personnel Office": walang salitang pangalan ng tao */
    public static boolean notAPerson(String name) {
        String[] words = WORDS.split(fold(name).toLowerCase(Locale.ROOT));
        boolean office = false;
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (OFFICE.contains(w)) office = true;
            else if (!FILLER.contains(w)) return false;
        }
        return office;
    }

    /** "Ana Cruz / Ben Reyes" (o "Ana Cruz/Ben Reyes"): dalawa o higit pang pangalan */
    public static List<String> people(String name) {
        List<String> out = new ArrayList<>();
        for (String p : name.split("\\s*/\\s*")) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    /** "Bayani Builders / Lakan Steel": dalawang company sa isang row (may espasyo sa paligid ng /) */
    public static boolean twoCompanies(String name) {
        return TWO_COMPANIES.matcher(name).find();
    }

    private static boolean isOther(String natureName) {
        return natureName != null && natureName.trim().equalsIgnoreCase("Other");
    }

    /**
     * Sinusuri ang mga row (sa ayos ng file; ang mga Excluded ay hindi kasama). Precedence: Duplicate, Needs attention, Ready.
     * @param existing mga company ng coordinator sa semester (kasama ang archived), approved lang
     * @param natures  mga nature na hindi archived
     */
    public static List<Checked> check(List<Row> rows, List<Existing> existing, List<Nature> natures) {
        Map<Long, Nature> natureById = new HashMap<>();
        for (Nature n : natures) natureById.put(n.id(), n);
        Map<String, Existing> existingByKey = new HashMap<>();
        Set<String> existingExact = new HashSet<>();
        for (Existing e : existing) {
            String k = key(e.name());
            Existing prev = existingByKey.get(k);
            if (!k.isEmpty() && (prev == null || (prev.archived() && !e.archived()))) existingByKey.put(k, e);
            existingExact.add(exactKey(e.name()));
        }
        Map<String, Integer> seenKey = new HashMap<>();
        Set<String> seenExact = new HashSet<>();

        List<Checked> out = new ArrayList<>();
        for (Row r : rows) {
            int line = r.line() == null ? 0 : r.line();
            List<Message> m = new ArrayList<>();
            String name = value(r.name());
            String address = value(r.address());
            String sup = value(r.supervisorName());
            String position = value(r.supervisorPosition());
            String contact = value(r.contactNumber());
            String supContact = value(r.supervisorContact());
            String email = value(r.supervisorEmail());
            String slots = value(r.slots());

            if (name.isEmpty()) m.add(new Message("name", "NAME_REQUIRED", "Enter the company name."));
            else if (name.length() > MAX_CELL) m.add(new Message("name", "NAME_TOO_LONG", "The company name is too long (max 255 characters)."));
            else if (SupervisorResolver.hasAngle(name)) m.add(new Message("name", "NAME_ANGLE", SupervisorResolver.NO_ANGLE));
            else if (twoCompanies(name) && !Boolean.TRUE.equals(r.keepName())) {
                m.add(new Message("name", "NAME_TWO", "Two companies in one row? Split it into two rows, or keep it as one name."));
            }

            if (address.isEmpty()) m.add(new Message("address", "ADDRESS_REQUIRED", "Enter the address."));
            else if (address.length() > MAX_CELL) m.add(new Message("address", "ADDRESS_TOO_LONG", "The address is too long (max 255 characters)."));
            else if (SupervisorResolver.hasAngle(address)) m.add(new Message("address", "ADDRESS_ANGLE", SupervisorResolver.NO_ANGLE));

            if (sup.isEmpty()) m.add(new Message("supervisorName", "SUPERVISOR_REQUIRED", "Enter the immediate supervisor's name."));
            else if (sup.length() > MAX_CELL) m.add(new Message("supervisorName", "SUPERVISOR_TOO_LONG", "The name is too long (max 255 characters)."));
            else if (SupervisorResolver.hasAngle(sup)) m.add(new Message("supervisorName", "SUPERVISOR_ANGLE", SupervisorResolver.NO_ANGLE));
            else if (people(sup).size() > 1) m.add(new Message("supervisorName", "SUPERVISOR_TWO", "Two names. Choose one."));
            else if (notAPerson(sup) && !Boolean.TRUE.equals(r.keepSupervisor())) {
                m.add(new Message("supervisorName", "SUPERVISOR_NOT_PERSON",
                        "This looks like an office, not a person. Enter the supervisor's name, or keep it as is."));
            }

            if (SupervisorResolver.hasAngle(position)) m.add(new Message("supervisorPosition", "POSITION_ANGLE", SupervisorResolver.NO_ANGLE));
            else if (position.length() > MAX_CELL) m.add(new Message("supervisorPosition", "POSITION_TOO_LONG", "The position is too long (max 255 characters)."));
            String contactProblem = SupervisorResolver.companyContactProblem(contact);
            if (contactProblem != null) m.add(new Message("contactNumber", "CONTACT_INVALID", contactProblem));
            String supContactProblem = SupervisorResolver.companyContactProblem(supContact);
            if (supContactProblem != null) m.add(new Message("supervisorContact", "SUPERVISOR_CONTACT_INVALID", supContactProblem));
            if (!email.isEmpty() && (email.length() > MAX_CELL || !EMAIL.matcher(email).matches())) {
                m.add(new Message("supervisorEmail", "EMAIL_INVALID", "Enter a valid email address, or leave it blank."));
            }

            if (r.natureId() != null) {
                Nature n = natureById.get(r.natureId());
                if (n == null) m.add(new Message("nature", "NATURE_UNKNOWN", "This nature isn't available. Choose another, or clear it."));
                else if (isOther(n.name())) {
                    String other = CompanyNatures.cleanOther(r.natureOther());
                    if (other == null) m.add(new Message("natureOther", "NATURE_OTHER_REQUIRED", CompanyNatures.OTHER_REQUIRED));
                    else if (other.length() > CompanyNatures.OTHER_MAX) m.add(new Message("natureOther", "NATURE_OTHER_TOO_LONG", CompanyNatures.OTHER_TOO_LONG));
                }
            } else if (!value(r.natureText()).isEmpty()) {
                m.add(new Message("nature", "NATURE_UNKNOWN", "\"" + value(r.natureText())
                        + "\" isn't one of the natures. Choose one, or clear it."));
            }

            if (!slots.isEmpty()) {
                int n = SLOTS.matcher(slots).matches() ? Integer.parseInt(slots) : -1;
                if (n < 1 || n > SLOTS_MAX) m.add(new Message("slots", "SLOTS_INVALID", "Slots must be a number from 1 to 500, or blank."));
            }

            // Duplicate: una ang existing, saka ang naunang row sa file
            Message dup = null;
            String k = key(name);
            String exact = exactKey(name);
            if (!k.isEmpty()) {
                boolean sameExact = existingExact.contains(exact) || seenExact.contains(exact);
                Existing e = existingByKey.get(k);
                Integer earlier = seenKey.get(k);
                if (e != null || earlier != null) {
                    if (Boolean.TRUE.equals(r.allowSimilar()) && !sameExact) {
                        dup = null;
                    } else if (Boolean.TRUE.equals(r.allowSimilar())) {
                        dup = new Message("name", "DUP_EXACT", "This exact name is already "
                                + (existingExact.contains(exact) ? "in your list" : "in the file") + ", so it can't be added twice.");
                    } else if (e != null) {
                        dup = e.archived()
                                ? new Message("name", "DUP_ARCHIVED", "Already in your list (archived): " + e.name() + ". Restore it instead.")
                                : new Message("name", "DUP_EXISTING", "Already in your list: " + e.name() + ".");
                    } else {
                        dup = new Message("name", "DUP_FILE", "Same company as line " + earlier + ".");
                    }
                }
                seenKey.putIfAbsent(k, line);
                seenExact.add(exact);
            }
            if (dup != null) m.add(0, dup);
            String status = dup != null ? DUPLICATE : m.isEmpty() ? READY : ATTENTION;
            out.add(new Checked(line, status, List.copyOf(m)));
        }
        return out;
    }

    /** Naitugma ang tinype na nature sa listahan (case-insensitive, walang tuldik, sa Java); null kapag wala */
    public static Long matchNature(String text, List<Nature> natures) {
        String t = exactKey(value(text));
        if (t.isEmpty()) return null;
        for (Nature n : natures) if (exactKey(n.name()).equals(t)) return n.id();
        return null;
    }

    /** null kapag blangko o mali (nasuri na ng check) */
    public static Integer slotsOf(String raw) {
        String s = value(raw);
        if (!SLOTS.matcher(s).matches()) return null;
        int n = Integer.parseInt(s);
        return n >= 1 && n <= SLOTS_MAX ? n : null;
    }
}
