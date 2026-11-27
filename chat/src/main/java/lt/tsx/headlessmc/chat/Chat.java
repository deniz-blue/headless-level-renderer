package lt.tsx.headlessmc.chat;

import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Description;

@Description("Sends a chat message, unsigned. Completes once written to the connection.")
public record Chat(@Description("message text, sent unsigned") String text) implements Action<Void> {
}
