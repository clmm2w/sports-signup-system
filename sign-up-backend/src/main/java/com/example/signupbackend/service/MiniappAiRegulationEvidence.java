package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationDocumentService.Document;
import com.example.signupbackend.utils.ContestGroupBirthdateRange;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapts agent-lab's exact scope, literal evidence and constrained age-rule evaluation to live regulations. */
@Service
public class MiniappAiRegulationEvidence {
    private static final String DATE = "(?:[12][0-9]{3}年[0-9]{1,2}月[0-9]{1,2}日|[12][0-9]{3}[-/.][0-9]{1,2}[-/.][0-9]{1,2})";
    private static final String AGE = "([0-9]{1,3})(?:周岁|岁)";
    private static final String BOUNDED_YEARS = "[,、:]?(?:须|应)?(?:年龄)?(?:年满|满)" + AGE
            + "(?:[,、;]|且|但|并|和|而)*(?:不满|未满)" + AGE;
    private static final Pattern BY_DATE = Pattern.compile("^(?:(?:年龄(?:计算)?)?(?:截至|截止到)|年龄(?:计算)?基准日(?:是|为|:))(?<date>"
            + DATE + ")" + BOUNDED_YEARS + "$");
    private static final Pattern AT_REFERENCE_DATE = Pattern.compile("^(?:年龄(?:计算)?)?以(?<date>" + DATE
            + ")为(?:年龄计算)?(?:基准日|准)" + BOUNDED_YEARS + "$");
    private static final Pattern INTERVAL_AT_DATE = Pattern.compile("^(?:年龄(?:计算)?)?以(" + DATE
            + ")为(?:年龄计算)?基准日[,、:]?(?:年龄(?:须|应)?(?:在|为))?" + AGE + "\\(含\\)(?:至|到|—|~)"
            + AGE + "\\(不含\\)(?:之间)?$");
    private static final String BIRTH_PREFIX = "(?:(?:参赛者|运动员)的?)?(?:出生日期(?:须|应)?(?:在|为)?|(?:必须|须|应)?出生于)";
    private static final String BIRTH_END = "\\((?:含首尾|含首尾两日|含起止日期|含起止日|含当日|均含|含|两端均含)\\)";
    private static final Pattern BIRTH_RANGE = Pattern.compile("^(?:" + BIRTH_PREFIX + ":?(" + DATE
            + ")(?:至|到|—|~)(" + DATE + ")(?:出生)?|(" + DATE + ")(?:至|到|—|~)(" + DATE + ")出生)" + BIRTH_END + "$");
    private static final Pattern UNRESTRICTED = Pattern.compile("^(?:年龄不限|报名年龄不限|不限年龄|不设(?:参赛)?年龄限制|出生日期不限)$");
    private static final Pattern AGE_CUE = Pattern.compile("年龄|周岁|[0-9]岁|出生|基准日|生日|龄段");
    private static final Pattern EXCEPTION = Pattern.compile("例外|破格|放宽|特殊情(?:况|形)|另行(?:认定|核定)|低龄上调|超龄下调|跨年龄组|闰[日年]");
    private static final Pattern AGE_EXCEPTION_SUBJECT = Pattern.compile("^(?:所有|全部|各)组(?:别)?|^(?:本赛事|本比赛|全体参赛者)");
    private static final Pattern POSSIBLE_DATE = Pattern.compile("^(?:以|截至|截止[至到]?)?[12][0-9]{3}(?:年|[-/.])");
    private static final Pattern PROJECT_HEADING = Pattern.compile("^(?:比赛|参赛|竞赛|报名)?项目:(.{1,40})$|^(.{1,40})项目$");
    private static final Pattern OTHER_GROUP = Pattern.compile("^[\\p{L}0-9·_-]{1,30}组(?:别)?(?:[:(]|年龄|报名|参赛|资格|要求|$)");
    private static final Pattern NUMBERING = Pattern.compile("^(?:#{1,6}\\s*|第[0-9一二三四五六七八九十百]+[章节条]\\s*|"
            + "[0-9一二三四五六七八九十百]+[、.]\\s*|\\([0-9一二三四五六七八九十百]+\\)\\s*)+");
    private static final Pattern MAJOR_HEADING = Pattern.compile("^(?:#{1,2}\\s+|第[0-9一二三四五六七八九十百]+[章节条]|[一二三四五六七八九十百]+、)");
    private static final Pattern NON_NORMATIVE = Pattern.compile("^(?:(?:报名|填表|年龄计算|年龄规则)?(?:示例|样例|举例|演示|样表|参考模板)"
            + "|旧版(?:条款|规程)|历史规则|原规定|(?:以下|下文)仅供(?:示例|演示|参考))[:.。()]?$");
    private static final String QUALIFICATION = "(?:户籍|户口|学籍|在校(?:生|学生|就读)|本校学生|在职职工|"
            + "资格证(?:书)?|等级证(?:书)?|段位证(?:书)?|级位证(?:书)?|技术等级|选拔)";
    private static final Pattern REQUIRED_QUALIFICATION = Pattern.compile(
            "(?:仅限|只限|只接受|限于).{0,28}" + QUALIFICATION
            + "|(?:必须|须|需|应当)(?:(?:已)?(?:持有|持|通过|具有|拥有|取得|获得|具备|属于|为|有)).{0,20}" + QUALIFICATION
            + "|(?:无|未|不具备).{0,14}" + QUALIFICATION + ".{0,12}(?:不得|不能|不予受理|不接受)"
            + "|(?:取得|获得|通过).{0,18}" + QUALIFICATION + ".{0,14}(?:才可|方可)(?:报名|参赛|参加)");
    private static final Pattern GENERAL_SUBJECT = Pattern.compile("^(?:所有|全部|各)?(?:参赛者|参赛人员|参赛选手|参赛运动员|运动员|选手|报名人员|报名运动员|"
            + "本赛事|本比赛|全体参赛者|组别|本项目|仅限|只限|只接受|限于|必须|须|需|应当|通过|无|未)");
    private static final Pattern DOCUMENT_WIDE_SUBJECT = Pattern.compile("^(?:本赛事|本比赛|全体参赛者|所有参赛者|所有组别|各组别)");
    private static final Pattern GROUP_REFERENCE = Pattern.compile("(?:[甲乙丙丁ABab]组|(?:儿童|少年|青少年|青年|成年|小学|初中|高中|大学)组|u[0-9]{1,2}组?)");
    private static final Pattern SUBMISSION = Pattern.compile("提交|上传|邮寄|现场交验|现场出示|携带|扫描");
    private static final Set<String> GENERAL_ELIGIBILITY_HEADINGS = Set.of("参赛资格", "报名资格", "参赛条件", "报名条件", "资格要求");
    private static final List<String> GROUP_SUFFIXES = List.of("", "年龄", "年龄条件", "年龄要求", "年龄限制", "参赛年龄",
            "参赛年龄条件", "参赛年龄要求", "年龄范围", "年龄规定", "出生日期", "出生日期要求", "出生日期范围",
            "报名条件", "报名资格", "参赛条件", "参赛资格");

    public Lookup lookup(Event expected, Document document, String projectName, String groupName) {
        return lookup(expected, document, projectName, groupName, false);
    }

    public Lookup lookup(Event expected, Document document, String projectName, String groupName, boolean groupUniqueAcrossProjects) {
        if (expected == null || expected.getId() == null || !"approved".equals(expected.getAuditStatus())) {
            return empty(Status.STALE);
        }
        if (document == null) return empty(Status.NOT_FOUND);
        if (!expected.hasRegulation()) return empty(document.status() == EventRegulationDocumentService.Status.AVAILABLE
                ? Status.STALE : Status.NOT_FOUND);
        if (!Objects.equals(expected.getId(), document.eventId())
                || !Objects.equals(EventRegulationDocumentService.versionFor(expected), document.version())
                || (expected.getRegulationFileName() != null && !expected.getRegulationFileName().isBlank()
                && !expected.getRegulationFileName().equals(document.fileName()))
                || !Objects.equals(expected.getRegulationUploadedAt(), document.uploadedAt())) {
            return empty(Status.STALE);
        }
        if (document.status() != EventRegulationDocumentService.Status.AVAILABLE) return empty(Status.UNSUPPORTED);
        if (compact(groupName).isEmpty() || compact(projectName).isEmpty()) return empty(Status.NOT_FOUND);

        var scan = new Scan(document, compact(projectName), compact(groupName), groupUniqueAcrossProjects);
        for (Block block : document.blocks()) {
            if (block.page() == 0 && block.text().contains("\t")) {
                scan.table(block);
            } else {
                for (String line : block.text().split("\\R")) {
                    if (!line.isBlank()) scan.line(new Citation(block.location(), line.strip()));
                }
            }
        }
        if (scan.matches.size() > 1) return empty(Status.AMBIGUOUS);
        if (scan.uncertain) return empty(Status.UNSUPPORTED);
        if (scan.matches.isEmpty()) return empty(Status.NOT_FOUND);
        Evidence match = scan.matches.get(0);
        return new Lookup(Status.VERIFIED, new Evidence(match.source(), match.rule(), List.copyOf(scan.qualifications)));
    }

    private static final class Scan {
        private final Document document;
        private final String project;
        private final String group;
        private final boolean groupUniqueAcrossProjects;
        private final List<Evidence> matches = new ArrayList<>();
        private final Set<Citation> qualifications = new LinkedHashSet<>();
        private ProjectScope projectScope = ProjectScope.UNSPECIFIED;
        private boolean otherGroupSection;
        private Citation projectHeading;
        private Heading pendingHeading;
        private boolean uncertain;
        private boolean referenceSection;

        Scan(Document document, String project, String group, boolean groupUniqueAcrossProjects) {
            this.document = document;
            this.project = project;
            this.group = group;
            this.groupUniqueAcrossProjects = groupUniqueAcrossProjects;
        }

        void line(Citation citation) {
            String text = normalizedLine(citation.quote());
            Heading heading = pendingHeading;
            pendingHeading = null;
            if (NON_NORMATIVE.matcher(text).matches()) {
                referenceSection = true;
                return;
            }
            if (referenceSection) {
                if (!MAJOR_HEADING.matcher(citation.quote()).find()) return;
                referenceSection = false;
                projectScope = ProjectScope.UNSPECIFIED;
                projectHeading = null;
            }
            if (MAJOR_HEADING.matcher(citation.quote()).find()) otherGroupSection = false;
            Matcher projectMatch = PROJECT_HEADING.matcher(text);
            if (projectMatch.matches() || project.equals(text)) {
                String name = project.equals(text) ? text : Objects.requireNonNullElse(projectMatch.group(1), projectMatch.group(2));
                projectScope = project.equals(name) ? ProjectScope.SELECTED : ProjectScope.OTHER;
                projectHeading = citation;
                otherGroupSection = false;
                return;
            }

            int separator = text.indexOf(':');
            String label = separator < 0 ? text : text.substring(0, separator);
            Scope scope = scope(label);
            if (scope != null) {
                otherGroupSection = !scope.applies();
                if (separator < 0 || separator == text.length() - 1) {
                    pendingHeading = new Heading(scope, citation);
                    if (heading != null && heading.scope().applies()) uncertain = true;
                } else if (scope.applies()) {
                    add(text.substring(separator + 1), citation, scope.citations());
                }
                return;
            }
            if (OTHER_GROUP.matcher(text).find() && !AGE_EXCEPTION_SUBJECT.matcher(text).find() && !sameGroupStatement(text)) {
                otherGroupSection = true;
                return;
            }

            if (heading != null && heading.scope().applies()
                    && (AGE_CUE.matcher(text).find() || dateLed(text) || requiredQualification(text))) {
                List<Citation> context = new ArrayList<>(heading.scope().citations());
                context.add(heading.citation());
                add(text, citation, context);
            } else if (projectScope != ProjectScope.OTHER && exceptionAffectsAge(text)) {
                uncertain = true;
            } else if (generalQualification(text, label, separator)) {
                qualifications.add(citation);
            }
        }

        void table(Block block) {
            pendingHeading = null;
            if (referenceSection) return;
            String[] cells = block.text().strip().split("\t", -1);
            String label = normalizedLine(cells[0]);
            Scope scope = scope(label);
            int bodyIndex = 1;
            if (project.equals(label) && cells.length >= 3 && isGroupLabel(normalizedLine(cells[1]), group)) {
                scope = new Scope(true, List.of());
                bodyIndex = 2;
            }
            if (scope == null || !scope.applies()) return;
            if (cells.length == bodyIndex + 1) {
                add(compact(cells[bodyIndex]), new Citation(block.location(), block.text().strip()), scope.citations());
            } else if (AGE_CUE.matcher(block.text()).find() || Arrays.stream(cells).anyMatch(cell -> dateLed(compact(cell)))) {
                uncertain = true;
            } else if (requiredQualification(compact(block.text()))) {
                qualifications.add(new Citation(block.location(), block.text().strip()));
            }
        }

        private boolean generalQualification(String text, String label, int separator) {
            if (separator >= 0) {
                boolean scoped = label.equals(project) || label.equals(project + "项目")
                        || projectScope != ProjectScope.OTHER && !otherGroupSection && GENERAL_ELIGIBILITY_HEADINGS.contains(label);
                return scoped && requiredQualification(text.substring(separator + 1));
            }
            if (sameGroupStatement(text)) return scope(group).applies() && requiredQualification(text);
            if (projectScope == ProjectScope.OTHER || !GENERAL_SUBJECT.matcher(text).find()) return false;
            if (otherGroupSection && !DOCUMENT_WIDE_SUBJECT.matcher(text).find()) return false;
            if (text.startsWith("本项目") && projectScope != ProjectScope.SELECTED) return false;
            return !GROUP_REFERENCE.matcher(text).find() && requiredQualification(text);
        }

        private boolean exceptionAffectsAge(String text) {
            if (!EXCEPTION.matcher(text).find()) return false;
            if (sameGroupStatement(text)) return true;
            return AGE_CUE.matcher(text).find()
                    && (!OTHER_GROUP.matcher(text).find() || AGE_EXCEPTION_SUBJECT.matcher(text).find());
        }

        private boolean sameGroupStatement(String text) {
            return text.startsWith(group) && text.substring(group.length())
                    .matches("^(?:的|可|仅限|只限|须|应|在|有|年龄|报名|参赛|特殊|[,:]).*");
        }

        private Scope scope(String label) {
            if (isPairedLabel(label)) return new Scope(true, List.of());
            if (!isGroupLabel(label, group)) return null;
            return switch (projectScope) {
                case SELECTED -> new Scope(true, List.of(projectHeading));
                case OTHER -> new Scope(false, List.of());
                case UNSPECIFIED -> new Scope(groupUniqueAcrossProjects, List.of());
            };
        }

        private boolean isPairedLabel(String label) {
            for (String projectLabel : List.of(project, project + "项目")) {
                for (String separator : List.of("", "·", "/", "-", "、")) {
                    String prefix = projectLabel + separator;
                    if (label.startsWith(prefix) && isGroupLabel(label.substring(prefix.length()), group)) return true;
                }
                for (String suffix : GROUP_SUFFIXES) {
                    if (label.equals(group + "(" + projectLabel + ")" + suffix)) return true;
                }
            }
            return false;
        }

        private void add(String text, Citation citation, List<Citation> context) {
            for (String sentence : text.split("(?<=。)")) {
                AgeRule rule = parseRule(sentence);
                if (rule != null) {
                    matches.add(new Evidence(new Source(document.fileName(), document.uploadedAt(), document.version(),
                            citation.location(), citation.quote(), context), rule));
                } else if (EXCEPTION.matcher(sentence).find() && AGE_CUE.matcher(sentence).find()) {
                    uncertain = true;
                } else if (requiredQualification(sentence)) {
                    qualifications.add(citation);
                } else if (AGE_CUE.matcher(sentence).find() || EXCEPTION.matcher(sentence).find() || dateLed(sentence)) {
                    uncertain = true;
                }
            }
        }
    }

    private static boolean requiredQualification(String text) {
        return REQUIRED_QUALIFICATION.matcher(text).results().anyMatch(match -> !SUBMISSION.matcher(match.group()).find());
    }

    private static boolean isGroupLabel(String label, String group) {
        if (!label.startsWith(group)) return false;
        return GROUP_SUFFIXES.contains(label.substring(group.length()));
    }

    private static boolean dateLed(String text) {
        return POSSIBLE_DATE.matcher(text).find();
    }

    private static AgeRule parseRule(String candidate) {
        String text = candidate.replaceFirst("[.。;；]$", "");
        try {
            Matcher byDate = BY_DATE.matcher(text);
            Matcher atReferenceDate = AT_REFERENCE_DATE.matcher(text);
            Matcher interval = INTERVAL_AT_DATE.matcher(text);
            if (byDate.matches()) return ageRule(byDate);
            if (atReferenceDate.matches()) return ageRule(atReferenceDate);
            if (interval.matches()) return ageRule(interval);
            Matcher births = BIRTH_RANGE.matcher(text);
            if (births.matches()) {
                LocalDate first = date(births.group(1) == null ? births.group(3) : births.group(1));
                LocalDate last = date(births.group(2) == null ? births.group(4) : births.group(2));
                return first.isAfter(last) ? null : new AgeRule(null, null, null, new ContestGroupBirthdateRange(first, last));
            }
            return UNRESTRICTED.matcher(text).matches() ? new AgeRule(null, null, null, null) : null;
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    private static AgeRule ageRule(Matcher rule) {
        LocalDate reference = date(rule.group(1));
        int minimum = Integer.parseInt(rule.group(2));
        int maximum = Integer.parseInt(rule.group(3));
        if (minimum >= maximum || maximum > 150) return null;
        return new AgeRule(reference, minimum, maximum, new ContestGroupBirthdateRange(
                reference.minusYears(maximum).plusDays(1), reference.minusYears(minimum)));
    }

    private static LocalDate date(String value) {
        String[] parts = value.split("[-/.年月日]");
        return LocalDate.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private static String normalizedLine(String text) {
        String normalized = Normalizer.normalize(Objects.toString(text, ""), Normalizer.Form.NFKC).strip();
        return compact(NUMBERING.matcher(normalized).replaceFirst(""));
    }

    private static String compact(String text) {
        return Normalizer.normalize(Objects.toString(text, ""), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+", "");
    }

    private static Lookup empty(Status status) {
        return new Lookup(status, null);
    }

    public enum Status { VERIFIED, NOT_FOUND, AMBIGUOUS, UNSUPPORTED, STALE }

    public enum Assessment { ELIGIBLE, TOO_OLD, TOO_YOUNG, NEED_BIRTHDATE, UNSUPPORTED_BIRTHDATE }

    public record Lookup(Status status, Evidence evidence) {}

    public record Evidence(Source source, AgeRule rule, List<Citation> additionalConditions) {
        public Evidence(Source source, AgeRule rule) {
            this(source, rule, List.of());
        }

        public Evidence {
            additionalConditions = List.copyOf(additionalConditions);
        }
    }

    public record Citation(String location, String quote) {}

    public record Source(String fileName, LocalDateTime uploadedAt, String version, String location, String quote,
                         List<Citation> scope) {
        public Source {
            scope = List.copyOf(scope);
        }
    }

    public record AgeRule(LocalDate referenceDate, Integer minimumAge, Integer maximumAgeExclusive,
                          ContestGroupBirthdateRange range) {
        public Assessment assess(LocalDate earliest, LocalDate latest) {
            if (range == null) return Assessment.ELIGIBLE;
            if (earliest == null || latest == null || latest.isBefore(earliest)) return Assessment.NEED_BIRTHDATE;
            if (referenceDate != null) {
                if (earliest.isAfter(referenceDate)) return Assessment.UNSUPPORTED_BIRTHDATE;
                if (latest.isAfter(referenceDate)) return Assessment.NEED_BIRTHDATE;
                if (earliest.equals(latest) && leapBirthday(earliest)) return Assessment.UNSUPPORTED_BIRTHDATE;
                if (birthdateCouldChangeLeapBoundary(earliest, latest)) return Assessment.NEED_BIRTHDATE;
                Assessment first = byYears(earliest);
                Assessment last = byYears(latest);
                return first == last ? first : Assessment.NEED_BIRTHDATE;
            }
            if (latest.isBefore(range.start())) return Assessment.TOO_OLD;
            if (earliest.isAfter(range.end())) return Assessment.TOO_YOUNG;
            return range.contains(earliest) && range.contains(latest) ? Assessment.ELIGIBLE : Assessment.NEED_BIRTHDATE;
        }

        private Assessment byYears(LocalDate birthdate) {
            int age = Period.between(birthdate, referenceDate).getYears();
            if (age < minimumAge) return Assessment.TOO_YOUNG;
            return age >= maximumAgeExclusive ? Assessment.TOO_OLD : Assessment.ELIGIBLE;
        }

        private boolean birthdateCouldChangeLeapBoundary(LocalDate earliest, LocalDate latest) {
            if (referenceDate.getMonth() != Month.FEBRUARY || referenceDate.getDayOfMonth() != 28) return false;
            return inScopeLeapDay(range.start(), earliest, latest) || inScopeLeapDay(range.end().plusDays(1), earliest, latest);
        }

        private static boolean inScopeLeapDay(LocalDate date, LocalDate earliest, LocalDate latest) {
            return leapBirthday(date) && !date.isBefore(earliest) && !date.isAfter(latest);
        }

        private static boolean leapBirthday(LocalDate date) {
            return date.getMonth() == Month.FEBRUARY && date.getDayOfMonth() == 29;
        }
    }

    private enum ProjectScope { UNSPECIFIED, SELECTED, OTHER }

    private record Scope(boolean applies, List<Citation> citations) {}

    private record Heading(Scope scope, Citation citation) {}
}
