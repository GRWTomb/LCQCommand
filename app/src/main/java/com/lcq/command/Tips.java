package com.lcq.command;

import java.util.Random;

/** 悬浮窗输入框里的随机一句话：每次打开悬浮窗换一条。 */
public final class Tips {

    /** 用户指定的文案。 */
    private static final String[] LIST = {
            "好好吃饭 乖乖睡觉",
            "钻研指令太烧脑，注意休息",
            "祝每一位服务器制作者都拥有一个火爆服务器！",
            "遇到bug了？请加入交流群反馈",
            "LLS有什么含义吗",
            "累了就休息，身体最重要",
            "LLS感谢您的使用",
            "一个人无聊？加入我们的交流群一起讨论吧",
            "指令写多了手都麻了，喝口水再来",
            "不确定指令就多测几次，别直接上正式服",
            "复制粘贴也能造出整座城",
            "凌晨三点还在调指令？早点睡",
            "分享给朋友一起建，更有意思",
            "眼睛难受时别揉，用温热毛巾敷眼1—2分钟放松一下，别硬撑。",
    };

    private static final Random RND = new Random();
    private static int last = -1;

    private Tips() { }

    /** 随机取一条，尽量不跟上次重复；只有一条时直接返回它。 */
    public static String next() {
        if (LIST.length == 0) return "";
        if (LIST.length == 1) { last = 0; return LIST[0]; }
        int i;
        do { i = RND.nextInt(LIST.length); } while (i == last);
        last = i;
        return LIST[i];
    }
}
