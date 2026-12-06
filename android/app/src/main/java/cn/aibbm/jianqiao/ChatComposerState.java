package cn.aibbm.jianqiao;

public final class ChatComposerState {
    public static final int ACTION_PLUS = 0;
    public static final int ACTION_SEND = 1;

    public static final int PICK_IMAGE = 1;
    public static final int PICK_VIDEO = 2;
    public static final int PICK_FILE = 3;

    private ChatComposerState() {}

    public static int resolveActionButton(String rawInput) {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            return ACTION_PLUS;
        }
        return ACTION_SEND;
    }

    public static String mimeTypeForPickKind(int pickKind) {
        switch (pickKind) {
            case PICK_IMAGE:
                return "image/*";
            case PICK_VIDEO:
                return "video/*";
            case PICK_FILE:
            default:
                return "*/*";
        }
    }

    public static String chooserTitleForPickKind(int pickKind) {
        switch (pickKind) {
            case PICK_IMAGE:
                return "选择图片";
            case PICK_VIDEO:
                return "选择视频";
            case PICK_FILE:
            default:
                return "选择文件";
        }
    }

    public static boolean panelVisibleAfterToggle(boolean currentlyOpen, boolean hasNonBlankText) {
        if (hasNonBlankText) {
            return false;
        }
        return !currentlyOpen;
    }

    public static boolean shouldConsumeBackPress(boolean panelVisible) {
        return panelVisible;
    }
}
