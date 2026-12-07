package cn.aibbm.jianqiao;

public final class ChatComposerState {
    public static final int ACTION_PLUS = 0;
    public static final int ACTION_SEND = 1;

    public static final int PICK_IMAGE = 1;
    public static final int PICK_VIDEO = 2;
    public static final int PICK_FILE = 3;
    public static final int PICK_CAMERA = 4;

    public static final int MAX_MULTI_PICK_COUNT = 9;

    private ChatComposerState() {}

    public static int resolveActionButton(String rawInput) {
        return resolveActionButton(rawInput, false);
    }

    public static int resolveActionButton(String rawInput, boolean hasChoiceDraft) {
        if (hasChoiceDraft || (rawInput != null && !rawInput.trim().isEmpty())) {
            return ACTION_SEND;
        }
        return ACTION_PLUS;
    }

    public static String mimeTypeForPickKind(int pickKind) {
        switch (pickKind) {
            case PICK_IMAGE:
                return "image/*";
            case PICK_CAMERA:
                return "image/jpeg";
            case PICK_VIDEO:
                return "video/*";
            case PICK_FILE:
            default:
                return "*/*";
        }
    }

    public static boolean allowsMultipleSelection(int pickKind) {
        return pickKind == PICK_IMAGE;
    }

    public static String chooserTitleForPickKind(int pickKind) {
        switch (pickKind) {
            case PICK_IMAGE:
                return "从相册选择";
            case PICK_CAMERA:
                return "拍摄照片";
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
