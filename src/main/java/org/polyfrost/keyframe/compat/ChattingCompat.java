package org.polyfrost.keyframe.compat;

public final class ChattingCompat {

    public interface Peek {
        boolean keyframe$peeking();

        void keyframe$setPeeking(boolean peeking);
    }

    public static Peek chatting;

    private ChattingCompat() {
    }

    public static boolean peeking() {
        return chatting != null && chatting.keyframe$peeking();
    }

    public static void setPeeking(boolean peeking) {
        if (chatting != null) chatting.keyframe$setPeeking(peeking);
    }

}
