package lt.tsx.headlessmc.chat;

import java.util.Optional;
import java.util.UUID;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Event;

@Description("A chat line shown to the session: player chat, disguised chat, or a system message outside the action bar")
public record ChatReceived(String text, Optional<UUID> sender) implements Event {
}
