package lt.tsx.headlessmc.tests;

import lt.tsx.headlessmc.api.Session;

public record ContractCheck(String name, Body body) {
    @FunctionalInterface
    public interface Body {
        void run(Session session, Stage stage) throws Exception;
    }
}
