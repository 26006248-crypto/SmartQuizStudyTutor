package service;

/**
 * Text for an AI feature plus whether it really came from the AI. When the AI is offline
 * (AIServiceException), fromAI is false, text holds a built-in fallback and notice says why.
 */
public class AIResult {
    private final String text;
    private final boolean fromAI;
    private final String notice;

    public AIResult(String text, boolean fromAI, String notice) {
        this.text = text;
        this.fromAI = fromAI;
        this.notice = notice == null ? "" : notice;
    }

    public String getText() { return text; }
    public boolean isFromAI() { return fromAI; }
    public String getNotice() { return notice; }
}
