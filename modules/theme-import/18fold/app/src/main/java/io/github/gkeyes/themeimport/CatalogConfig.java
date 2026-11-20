package io.github.gkeyes.themeimport;

import android.content.SharedPreferences;
import java.util.EnumSet;
import java.util.Map;

/** Process snapshot: hook hot paths perform no IPC. */
public final class CatalogConfig {
    static final String GROUP = "catalog";

    enum Option {
        SHOP("shop", "按手机上报设备类型", "影响已适配的商店请求，不改变系统机型。", "在线商店", true),
        THEME("home_theme", "主题首页使用手机目录", "主题推荐和分页走原生手机路径。", "首页目录", true),
        HYBRID("home_hybrid", "综合推荐使用手机目录", "只切换综合推荐和分页，不联动其他栏目。", "首页目录", true),
        WALLPAPER("home_wallpaper", "壁纸首页使用手机目录", "切换壁纸推荐和分页，保留原布局。", "首页目录", true),
        VIDEO("home_video", "视频壁纸首页使用手机目录", "切换视频壁纸推荐和分页，不改变播放或应用校验。", "首页目录", true),
        WIDGET("widget", "小组件使用手机目录", "只切换主题详情中的小组件列表，不改下载或购买校验。", "主题详情", true),
        DESKTOP_WIDGET("desktop_widget_home", "使用手机推荐目录", "只切换桌面小组件添加页的推荐目录；在 LSPosed 勾选「智能助理」后生效。", "桌面小组件", true),
        DESKTOP_WIDGET_TERMINAL("desktop_widget_terminal", "推荐首页按手机上报（实验）", "需同时开启上方开关。仅对推荐首页和分页上报手机类型，不改其他请求。", "桌面小组件", true),
        DESKTOP_WIDGET_CATEGORY("desktop_widget_category", "功能分类使用手机目录", "只适配功能分类页与分页，独立于推荐首页，不影响导航和添加校验。", "桌面小组件", true);

        final String key, title, summary, group;
        final boolean defaultEnabled;

        Option(String key, String title, String summary, String group, boolean defaultEnabled) {
            this.key = key;
            this.title = title;
            this.summary = summary;
            this.group = group;
            this.defaultEnabled = defaultEnabled;
        }
    }

    private static volatile EnumSet<Option> current = readOptions(Map.of());

    private CatalogConfig() { }

    public static void load(SharedPreferences prefs) {
        current = readOptions(prefs.getAll());
    }

    static EnumSet<Option> readOptions(Map<String, ?> values) {
        EnumSet<Option> enabled = EnumSet.noneOf(Option.class);
        for (Option option : Option.values()) {
            Object value = values.get(option.key);
            if (value instanceof Boolean ? (Boolean) value : option.defaultEnabled) enabled.add(option);
        }
        return enabled;
    }

    static boolean enabled(Option option) { return current.contains(option); }
    public static boolean shop() { return enabled(Option.SHOP); }
    public static boolean widget() { return enabled(Option.WIDGET); }
}
