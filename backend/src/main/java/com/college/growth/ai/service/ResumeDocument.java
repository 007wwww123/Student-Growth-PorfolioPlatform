package com.college.growth.ai.service;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 结构化简历：固定抬头 + 基本信息 + 分段内容。
 *
 * <p>模型仍按纯文本输出，后端把它解析成页面与 Word 共用的结构。这样做的原因有两点：</p>
 * <ol>
 *   <li>页面预览与 Word 导出必须同源，否则同一份简历会出现两套排版；</li>
 *   <li>解析必须「只搬运、不丢字」——认不出的行放回当前段落，整篇都认不出时落到
 *       「简历正文」，保证模型输出的事实一条都不会因为排版改版被吞掉。</li>
 * </ol>
 *
 * <p>基本信息优先采用档案里的稳定字段（姓名 / 专业 / 班级 / 入学年份），再用模型整理出的
 * 字段补齐性别、民族、籍贯等；联系方式与身份证字段不进入简历。</p>
 */
public record ResumeDocument(
        String title,
        String subtitle,
        String tagline,
        String lead,
        List<BasicField> basics,
        List<Section> sections) {

    public static final String TITLE = "个人简历";

    public static final String SUBTITLE = "Personal resume";

    public static final String TAGLINE = "细心从每一个小细节开始。";

    public static final String BASIC = "基本信息";

    private static final Map<String, String> SECTION_ALIASES;

    private static final List<String> BASIC_ORDER = List.of(
            "姓名", "性别", "民族", "出生年月", "籍贯", "政治面貌",
            "专业", "班级", "毕业院校", "学历", "入学年份");

    /** 档案抬头里可以直接写进简历的字段；学号与学年属于平台内部口径，不放正文。 */
    private static final Set<String> HEADER_BASICS = Set.of(
            "姓名", "性别", "民族", "籍贯", "专业", "班级", "入学年份");

    /** 联系方式与身份证信息即使模型写出来也不渲染。 */
    private static final Set<String> DENY_BASIC_LABELS = Set.of(
            "身份证", "身份证号", "手机", "手机号", "电话", "联系电话",
            "邮箱", "电子邮箱", "紧急联系人", "紧急联系电话", "宿舍号",
            "家庭经济状况", "家庭结构");

    private static final String YEAR_MONTH = "(?:(?:19|20)\\d{2}(?:[./-]\\d{1,2})?|(?:19|20)\\d{2}年\\d{1,2}月)";

    /** 经历首行：「2024.09-2025.06　某某单位　担任角色」。 */
    private static final Pattern PERIOD = Pattern.compile(
            "^(" + YEAR_MONTH + "\\s*(?:-|–|—|~|～|至)\\s*(?:" + YEAR_MONTH + "|至今|现在|今))\\s*(.*)$");

    private static final Pattern WIDE_SEPARATOR = Pattern.compile("[\\s\\u3000]{2,}|[|｜]|\\u3000");

    static {
        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("基本信息", BASIC);
        aliases.put("个人信息", BASIC);
        aliases.put("教育背景", "教育背景");
        aliases.put("教育经历", "教育背景");
        aliases.put("实习经历", "实习经历");
        aliases.put("工作经历", "实习经历");
        aliases.put("实习/工作经历", "实习经历");
        aliases.put("实践经历", "校园经历");
        aliases.put("校园经历", "校园经历");
        aliases.put("校园实践", "校园经历");
        aliases.put("项目经历", "校园经历");
        aliases.put("项目/竞赛/科研经历", "校园经历");
        aliases.put("项目、竞赛与科研经历", "校园经历");
        aliases.put("竞赛经历", "校园经历");
        aliases.put("科研经历", "校园经历");
        aliases.put("技能证书", "技能证书");
        aliases.put("技能与证书", "技能证书");
        aliases.put("专业技能", "技能证书");
        aliases.put("证书与荣誉", "技能证书");
        aliases.put("证书荣誉", "技能证书");
        aliases.put("荣誉奖项", "技能证书");
        aliases.put("获奖经历", "技能证书");
        aliases.put("技能特长", "技能证书");
        aliases.put("自我评价", "自我评价");
        aliases.put("个人评价", "自我评价");
        aliases.put("职业意向", "职业意向");
        aliases.put("求职意向", "职业意向");
        SECTION_ALIASES = Map.copyOf(aliases);
    }

    /** 一个基本信息字段。label 为空表示模型给出的整行说明。 */
    public record BasicField(String label, String value) {
    }

    /** 一个内容段落，例如「教育背景」。 */
    public record Section(String title, List<Block> blocks) {
    }

    /**
     * 段内一个经历或一段说明。
     *
     * <p>带 period/organization/role 的块渲染成三列经历抬头；都为空的块只渲染明细。</p>
     */
    public record Block(String period, String organization, String role, List<Line> lines) {
    }

    /** 一条明细；bullet=true 表示模型用「· 」引出的条目。 */
    public record Line(String text, boolean bullet) {
    }

    /** 解析模型输出的纯文本；空白内容返回 EC-50201。 */
    public static ResumeDocument parse(String content) {
        return parse(content, null);
    }

    /** 解析模型输出，并用档案抬头补齐基本信息。 */
    public static ResumeDocument parse(String content, ResumeFacts facts) {
        if (content == null || content.isBlank()) {
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID, "简历内容为空，请重新生成");
        }

        List<String> lines = new ArrayList<>(content.lines()
                .map(ResumeDocument::cleanLine)
                .filter(line -> !line.isEmpty())
                .toList());
        if (!lines.isEmpty() && (TITLE.equals(lines.get(0)) || SUBTITLE.equalsIgnoreCase(lines.get(0)))) {
            lines.remove(0);
        }

        List<BasicField> parsedBasics = new ArrayList<>();
        List<Section> sections = new ArrayList<>();
        List<String> lead = new ArrayList<>();
        boolean inBasics = false;
        Section current = null;

        for (String line : lines) {
            String title = heading(line);
            if (title != null) {
                inBasics = BASIC.equals(title);
                if (inBasics) {
                    current = null;
                } else {
                    current = new Section(title, new ArrayList<>());
                    sections.add(current);
                }
                continue;
            }
            if (inBasics) {
                parsedBasics.add(parseBasic(line));
                continue;
            }
            if (current == null) {
                lead.add(line);
                continue;
            }
            append(current, line);
        }

        // 模型完全没有按段名输出时，整篇落到「简历正文」，不丢任何内容。
        if (sections.isEmpty() && parsedBasics.isEmpty()) {
            Section fallback = new Section("简历正文", new ArrayList<>());
            for (String line : lines) {
                append(fallback, line);
            }
            sections.add(fallback);
            lead.clear();
        }

        return new ResumeDocument(TITLE, SUBTITLE, TAGLINE, String.join(" ", lead).trim(),
                mergeBasics(parsedBasics, facts == null ? null : facts.header()), sections);
    }

    private static String cleanLine(String raw) {
        String value = raw.replace('\u00a0', ' ').trim();
        value = value.replaceFirst("^#{1,6}\\s*", "");
        value = value.replaceFirst("^\\*\\*", "").replaceFirst("\\*\\*$", "");
        value = value.replaceFirst("^>\\s*", "");
        return value.trim();
    }

    /** 只认固定段名（及少量同义写法），避免把「主修课程：」这类正文误判成段名。 */
    private static String heading(String line) {
        String value = line.trim();
        if (value.startsWith("【") && value.endsWith("】") && value.length() <= 20) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return SECTION_ALIASES.get(value);
    }

    private static BasicField parseBasic(String line) {
        String[] parts = line.split("[：:]", 2);
        if (parts.length < 2) {
            return new BasicField("", line);
        }
        String label = parts[0].replaceAll("[\\s\\u3000]", "").trim();
        return new BasicField(label, parts[1].trim());
    }

    private static void append(Section section, String line) {
        List<Block> blocks = section.blocks();
        if (isBullet(line)) {
            Block block = blocks.isEmpty() ? null : blocks.get(blocks.size() - 1);
            if (block == null) {
                block = new Block("", "", "", new ArrayList<>());
                blocks.add(block);
            }
            block.lines().add(new Line(stripBullet(line), true));
            return;
        }

        Matcher matcher = PERIOD.matcher(line);
        if (matcher.matches()) {
            String[] parts = splitOrgRole(matcher.group(2).trim());
            blocks.add(new Block(matcher.group(1).trim(), parts[0], parts[1], new ArrayList<>()));
            return;
        }

        Block block = blocks.isEmpty() ? null : blocks.get(blocks.size() - 1);
        if (block == null) {
            block = new Block("", "", "", new ArrayList<>());
            blocks.add(block);
        }
        block.lines().add(new Line(line, false));
    }

    private static boolean isBullet(String line) {
        return line.startsWith("·") || line.startsWith("•") || line.startsWith("●")
                || line.startsWith("- ") || line.startsWith("* ") || line.startsWith("– ");
    }

    private static String stripBullet(String line) {
        String value = line.trim();
        while (!value.isEmpty() && "·•●-*–".indexOf(value.charAt(0)) >= 0) {
            value = value.substring(1).trim();
        }
        return value;
    }

    private static String[] splitOrgRole(String text) {
        if (text.isBlank()) {
            return new String[]{"", ""};
        }
        List<String> parts = new ArrayList<>();
        for (String part : WIDE_SEPARATOR.split(text)) {
            String value = part.trim();
            if (!value.isEmpty()) {
                parts.add(value);
            }
        }
        if (parts.size() >= 2) {
            return new String[]{parts.get(0), String.join(" ", parts.subList(1, parts.size()))};
        }
        String[] single = text.split("\\s+", 2);
        if (single.length == 2 && !single[0].isBlank() && !single[1].isBlank()) {
            return new String[]{single[0].trim(), single[1].trim()};
        }
        return new String[]{text.trim(), ""};
    }

    private static List<BasicField> mergeBasics(List<BasicField> parsed, Map<String, String> header) {
        Map<String, String> values = new LinkedHashMap<>();
        if (header != null) {
            for (String label : BASIC_ORDER) {
                if (!HEADER_BASICS.contains(label)) {
                    continue;
                }
                String value = header.get(label);
                if (value != null && !value.isBlank()) {
                    values.put(label, value.trim());
                }
            }
        }

        List<BasicField> extras = new ArrayList<>();
        for (BasicField field : parsed) {
            String label = field.label() == null ? "" : field.label().trim();
            String value = field.value() == null ? "" : field.value().trim();
            if (value.isEmpty() || DENY_BASIC_LABELS.contains(label)) {
                continue;
            }
            if (label.isEmpty()) {
                extras.add(new BasicField("", value));
            } else {
                values.putIfAbsent(label, value);
            }
        }

        List<BasicField> result = new ArrayList<>();
        for (String label : BASIC_ORDER) {
            String value = values.remove(label);
            if (value != null && !value.isBlank()) {
                result.add(new BasicField(label, value));
            }
        }
        values.forEach((label, value) -> result.add(new BasicField(label, value)));
        result.addAll(extras);
        return result;
    }
}
