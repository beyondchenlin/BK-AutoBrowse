package com.example.videobrowseassistant;

import java.util.Locale;

/**
 * Single user-requested accessibility review. These are semantic clues, not an
 * authenticated platform adapter, and never an authorization for automated actions.
 */
final class PublicPageObservation {
    enum Page { UNKNOWN, NON_VIDEO, VIDEO_CANDIDATE }
    enum Value { UNKNOWN, YES, NO }

    final Page page;
    final Value like;
    final Value favorite;

    private PublicPageObservation(Page page, Value like, Value favorite) {
        this.page = page;
        this.like = like;
        this.favorite = favorite;
    }

    static PublicPageObservation unknown() {
        return new PublicPageObservation(Page.UNKNOWN, Value.UNKNOWN, Value.UNKNOWN);
    }

    static final class Builder {
        private boolean nonVideo;
        private int player;
        private int comment;
        private final StateClue like = new StateClue();
        private final StateClue favorite = new StateClue();

        void block() {
            nonVideo = true;
        }

        void observe(CharSequence actionDescription, CharSequence stateDescription) {
            String action = canonical(actionDescription);
            String state = canonical(stateDescription);
            switch (action) {
                case "登录":
                case "注册":
                case "发送消息":
                case "输入消息":
                case "确认支付":
                case "立即支付":
                case "转账":
                case "验证码":
                case "log in":
                case "sign in":
                case "send message":
                case "confirm payment":
                case "pay now":
                    block();
                    break;
                case "播放视频":
                case "暂停视频":
                case "播放此视频":
                case "play video":
                case "pause video":
                    player++;
                    break;
                case "评论":
                case "查看评论":
                case "打开评论":
                case "comments":
                case "view comments":
                    comment++;
                    break;
                case "点赞":
                case "like":
                    like.add(explicitState(state, true));
                    break;
                case "收藏":
                case "favorite":
                case "save":
                    favorite.add(explicitState(state, false));
                    break;
                case "已点赞":
                case "取消点赞":
                case "liked":
                case "unlike":
                    like.add(combine(Value.YES, explicitState(state, true)));
                    break;
                case "未点赞":
                case "not liked":
                    like.add(combine(Value.NO, explicitState(state, true)));
                    break;
                case "已收藏":
                case "取消收藏":
                case "saved":
                case "remove from favorites":
                case "remove from saved":
                    favorite.add(combine(Value.YES, explicitState(state, false)));
                    break;
                case "未收藏":
                case "not saved":
                    favorite.add(combine(Value.NO, explicitState(state, false)));
                    break;
                default:
                    // Counts, arbitrary labels and unknown controls are not evidence.
                    break;
            }
        }

        PublicPageObservation finish(boolean partial) {
            if (nonVideo) {
                return new PublicPageObservation(Page.NON_VIDEO, Value.UNKNOWN, Value.UNKNOWN);
            }
            if (partial || player != 1 || comment != 1) {
                return unknown();
            }
            return new PublicPageObservation(Page.VIDEO_CANDIDATE, like.value(), favorite.value());
        }
    }

    private static final class StateClue {
        private int controls;
        private Value result = Value.UNKNOWN;

        void add(Value value) {
            controls++;
            result = controls == 1 ? value : Value.UNKNOWN;
        }

        Value value() {
            return controls == 1 ? result : Value.UNKNOWN;
        }
    }

    private static Value combine(Value action, Value state) {
        return state == Value.UNKNOWN || action == state ? action : Value.UNKNOWN;
    }

    private static Value explicitState(String state, boolean like) {
        if (like) {
            if ("已点赞".equals(state) || "liked".equals(state)) {
                return Value.YES;
            }
            if ("未点赞".equals(state) || "not liked".equals(state)) {
                return Value.NO;
            }
        } else {
            if ("已收藏".equals(state) || "saved".equals(state)) {
                return Value.YES;
            }
            if ("未收藏".equals(state) || "not saved".equals(state)) {
                return Value.NO;
            }
        }
        return Value.UNKNOWN;
    }

    private static String canonical(CharSequence text) {
        if (text == null || text.length() > 48) {
            return "";
        }
        return text.toString().trim().toLowerCase(Locale.ROOT);
    }
}
