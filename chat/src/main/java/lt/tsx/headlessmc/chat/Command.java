package lt.tsx.headlessmc.chat;

import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Description;

@Description("Runs a command as the session's player. A leading slash is optional. Completes once written to the connection.")
public record Command(@Description("command text, with or without the leading slash") String text) implements Action<Void> {
}
