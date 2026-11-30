package org.ruoyi.nail.creation.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 本地零延迟美甲设计语义扩写与清洗器（兜底防呆层）：
 * 解决普通消费者输入过短、口语化、含糊（如“显白”、“过年”、“好看一点”、“秋冬”）时生图平庸的问题。
 * 1. 清洗无视觉意义的口语废词（“帮我画一个”、“小红书那种”、“谢谢”等）；
 * 2. 对短提示词/缺视觉锚点的描述，按美甲行业高赞配方补全底胶透度、色系层次、跳指纹样与光学工艺；
 * 3. 同时提供中文润色结果，供前端“AI 帮写/润色”在 LLM 不可用时零延迟兜底。
 */
@Component
public class NailPromptEnricher {

    private static final Pattern FILLER_PATTERN = Pattern.compile(
        "(请?帮我(生成|画|做|设计|弄)(一?[个张款套副])?|我想(要|做|看)(一?[个张款套副])?|"
            + "给我(来|做|画|推荐)(一?[个张款套副])?|小红书(那种|同款|爆款)?|抖音(那种|同款)?|"
            + "图生图|谢谢|拜托|可以吗|怎么样|美甲|穿戴甲)");

    private static final Pattern HAS_VISUAL_DETAIL = Pattern.compile(
        "猫眼|玻璃珠|果冻|腮红|法式|湘绣|苗银|青花|雕花|浮雕|渐变|镜面|极光|珍珠|贝壳|金箔|金丝|银边|星轨|蝴蝶|山茶|蕾丝|琥珀|玳瑁|格纹|棋盘|水波纹|晕染|亮片|细闪|碎钻");

    private record Formula(Pattern matcher, String englishVisual, String chineseDesigner) { }

    private static final List<Formula> FORMULAS = List.of(
        new Formula(Pattern.compile("过年|新年|春节|本命年|酒红|车厘子|正红|红"),
            "luminous translucent ruby-cherry jelly red gradient with silk-velvet magnetic cat-eye glow, paired with delicate champagne fine gold-foil flakes and miniature pearl accent on two hero nails",
            "显白车厘子冰透酒红果冻底色，叠加丝绒玻璃珠猫眼追光，无名指点缀细碎香槟金箔与微缩珍珠跳指，通透建构镜面封层"),
        new Formula(Pattern.compile("秋冬|冬天|秋天|美拉德|焦糖|琥珀|咖|棕|奶茶|栗子"),
            "warm caramel-amber and toasted chestnut sheer syrup gradient with subtle tortoise-shell translucent depth, velvety champagne magnetic cat-eye sheen and fine gold-leaf veining on accent nails",
            "秋冬显白焦糖琥珀与烤栗子透色晕染，叠加香槟丝绒猫眼柔光，跳指点缀细金丝金箔与微透玳瑁层次，高级温润显手白"),
        new Formula(Pattern.compile("婚甲|新娘|订婚|结婚|礼服|白纱|山茶"),
            "ethereal bridal milky-sheer pearl glaze over translucent blush builder gel, featuring delicate 3D sculpted white camellia floral relief, miniature freshwater pearls and soft iridescent moonlight shimmer on accent nails",
            "新娘高定奶白冰透珍珠釉底色，无名指精绘立体白山茶雕花点缀极细淡水珍珠，其余甲面配月光极光细闪与柔雾腮红，温柔仙气"),
        new Formula(Pattern.compile("非遗|湘绣|国风|汉服|新中式|旗袍|青花|瓷"),
            "translucent celadon-porcelain milky gel glaze featuring delicate traditional Chinese silk-embroidery floral linework in indigo or jade tones accented with fine gold-thread detailing on two hero nails",
            "新中式冰透青白瓷釉底色，无名指精绘湖湘非遗湘绣细金丝缠枝花纹，留白清透克制，温润高级显白"),
        new Formula(Pattern.compile("甜酷|辣妹|暗黑|酷|苗银|银|黑|星轨|y2k|千禧", Pattern.CASE_INSENSITIVE),
            "sheer cool-ice moonlight translucent base layered with sculpted liquid-silver starlight curves, fine metallic micro-rim detailing and restrained luminous aurora shift on accent nails",
            "冰透月光极光底色，叠加手工苗银立体液态银星轨浮雕与极细银边勾勒，留白通透甜酷高级"),
        new Formula(Pattern.compile("青提|抹茶|绿|春夏|清新|薄荷|翡翠|玉"),
            "crystal-clear muscat grape green sheer syrup gradient with dense porcelain-white glass-bead magnetic cat-eye halo and glossy watery builder-gel depth",
            "清透青提冰萃绿果冻渐变，高密瓷白玻璃珠猫眼追光光圈，镜面建构水光封层，春夏清爽显白"),
        new Formula(Pattern.compile("蜜桃|腮红|纯欲|粉|温柔|少女|初恋|草莓"),
            "dewy translucent peach-milk blush aura softly diffused at the center over sheer glossy nude builder gel, finished with ultra-thin moonlight micro-shimmer French tips",
            "低饱和蜜桃裸粉果冻腮红中心晕染，搭配极细月光极光微法式细闪边，水润纯欲显白"),
        new Formula(Pattern.compile("通勤|日常|气质|上班|百搭|低调|裸|法式|静奢"),
            "effortless sheer milky-oat nude syrup builder gel with ultra-thin champagne micro-French tips and one subtle pearl-sheen accent nail, refined clean-girl elegance",
            "低饱和奶杏冰透果冻裸色建构打底，配极细香槟月光微法式边与单指柔雾珠光跳色，低调显白日常通勤百搭"),
        new Formula(Pattern.compile("显白|白"),
            "skin-brightening translucent rose-amber syrup jelly gradient with a luminous porcelain glass-bead magnetic cat-eye halo and crisp mirror top coat",
            "极度显手白的清透玫瑰琥珀果冻渐变，叠加瓷白玻璃珠猫眼追光光圈，干净通透镜面封层")
    );

    public String cleanUserInput(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String cleaned = FILLER_PATTERN.matcher(raw.trim()).replaceAll(" ")
            .replaceAll("[\\s，,。！!？?]+", " ")
            .trim();
        return cleaned.isEmpty() ? raw.trim() : cleaned;
    }

    /**
     * 当用户输入过短或缺少具体视觉工艺描述时，自动注入对应高赞视觉配方，保证底层文生图不平庸。
     */
    public String enrichForPrompt(String rawPrompt, String finish, String designStyle, String refScene) {
        if (!StringUtils.hasText(rawPrompt)) {
            if ("OOTD_MATCH".equals(refScene)) {
                return "refined translucent press-on nail set harmoniously echoing the uploaded outfit's exact color palette, fabric sheen and mood, with delicate salon cat-eye or micro-shimmer accents";
            }
            if ("STYLE_REMIX".equals(refScene)) {
                return "elevated salon-realistic handcrafted press-on nail set reinterpreting the uploaded nail reference with cleaner translucent builder-gel depth and refined micro-craftsmanship";
            }
            return defaultEnglishFormula(designStyle, finish);
        }
        String trimmed = rawPrompt.trim();
        String cleaned = cleanUserInput(trimmed);
        boolean detailed = cleaned.length() >= 18 && HAS_VISUAL_DETAIL.matcher(cleaned).find();
        if (detailed) {
            return trimmed;
        }
        List<String> matchedVisuals = new ArrayList<>(2);
        for (Formula f : FORMULAS) {
            if (f.matcher().matcher(trimmed).find()) {
                matchedVisuals.add(f.englishVisual());
                if (matchedVisuals.size() >= 2) {
                    break;
                }
            }
        }
        if (matchedVisuals.isEmpty()) {
            matchedVisuals.add(defaultEnglishFormula(designStyle, finish));
        }
        return cleaned + " — designer visual execution: " + String.join("; ", matchedVisuals);
    }

    /**
     * 为前端“AI 帮写/润色灵感”提供即时中文高定描述兜底。
     */
    public String enrichChineseForUi(String rawPrompt, String shape, String finish, String designStyle, String refScene) {
        String trimmed = rawPrompt == null ? "" : rawPrompt.trim();
        if ("OOTD_MATCH".equals(refScene) && trimmed.length() < 8) {
            return "提取参考穿搭的主色调与织物质感，冰透果冻建构打底，配柔和玻璃珠猫眼追光与两指精致微距跳色呼应，高级显白";
        }
        if ("STYLE_REMIX".equals(refScene) && trimmed.length() < 8) {
            return "保留参考美甲的整体氛围与配色层次，升级为清透沙龙建构质感与细腻玻璃珠猫眼光泽，线条更精致显手白";
        }
        for (Formula f : FORMULAS) {
            if (StringUtils.hasText(trimmed) && f.matcher().matcher(trimmed).find()) {
                String prefix = trimmed.length() >= 4 ? "以「" + cleanUserInput(trimmed) + "」为灵感，" : "";
                return prefix + f.chineseDesigner();
            }
        }
        if ("SWEET_COOL".equals(designStyle) || "Y2K".equals(designStyle)) {
            return "冰透月光极光底色，叠加极细液态银星轨浮雕与微闪碎钻跳指，清透显白甜酷高级";
        }
        if ("QUIET_LUXURY".equals(designStyle) || "OLD_MONEY".equals(designStyle)) {
            return "温润乳白玉釉奶浴底色，配极细香槟金丝线描与微缩珍珠点缀，低调克制显手白";
        }
        if (StringUtils.hasText(trimmed)) {
            return "围绕「" + cleanUserInput(trimmed) + "」定制，清透果冻建构底色配瓷白玻璃珠猫眼追光，无名指点缀精致微距跳色装饰，自然镜面封层显手白";
        }
        return "低饱和蜜桃奶杏冰透果冻晕染，叠加细腻瓷白玻璃珠猫眼追光与极细月光微法式边，温柔高级显手白";
    }

    private static String defaultEnglishFormula(String designStyle, String finish) {
        if ("SWEET_COOL".equals(designStyle) || "Y2K".equals(designStyle)) {
            return "sheer cool moonlight translucent base with delicate sculpted liquid-silver starlight accents and subtle iridescent aurora sheen";
        }
        if ("QUIET_LUXURY".equals(designStyle) || "OLD_MONEY".equals(designStyle)) {
            return "milky sheer champagne-ivory builder gel with restrained fine gold-thread micro-details and soft pearl sheen on two accent nails";
        }
        if ("JELLY".equals(finish) || "AURA".equals(finish)) {
            return "dewy sheer peach-blush syrup jelly gradient with soft airbrushed aura glow and crystal-clear glossy top coat";
        }
        return "translucent rose-champagne syrup gel base with a luminous fine glass-bead magnetic cat-eye halo and restrained delicate pearl accent on two hero nails";
    }
}
