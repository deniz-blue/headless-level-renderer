package lt.tsx.hlr.companion.http;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelViewOptions;

record PictureRequest(Optional<CameraPose> pose, int width, int height, LevelViewOptions options) {
    private static final List<String> POSE_PARAMETERS = List.of("x", "y", "z", "yaw", "pitch");
    private static final List<String> NUMBER_PARAMETERS = List.of("x", "y", "z", "yaw", "pitch", "width", "height", "brightness", "fieldOfView", "distanceInChunks");
    private static final String SMOOTH_LIGHTING = "smoothLighting";

    static PictureRequest overlooking(int x, int y, int z) {
        LevelViewOptions defaults = LevelViewOptions.DEFAULT;
        LevelViewOptions nearby = new LevelViewOptions(defaults.brightness(), defaults.fieldOfView(), 4, defaults.smoothLighting());
        return new PictureRequest(Optional.of(new CameraPose(x + 0.5, y + 16, z + 0.5, 0, 35)), 854, 480, nearby);
    }

    static PictureRequest fromQuery(Map<String, String> query) {
        Map<String, BigDecimal> numbers = new HashMap<>();
        for (String name : NUMBER_PARAMETERS) if (query.containsKey(name)) numbers.put(name, number(name, query.get(name)));
        String smoothLighting = query.getOrDefault(SMOOTH_LIGHTING, "true");
        if (!smoothLighting.equals("true") && !smoothLighting.equals("false")) throw new RequestFailure(SMOOTH_LIGHTING + " must be true or false");
        for (String name : query.keySet()) {
            if (!NUMBER_PARAMETERS.contains(name) && !name.equals(SMOOTH_LIGHTING)) throw new RequestFailure("unknown parameter " + name);
        }
        Optional<CameraPose> pose = POSE_PARAMETERS.stream().anyMatch(numbers::containsKey) ? Optional.of(pose(numbers)) : Optional.empty();
        int width = wholeNumber(numbers, "width", 854);
        int height = wholeNumber(numbers, "height", 480);
        LevelViewOptions defaults = LevelViewOptions.DEFAULT;
        float brightness = decimal(numbers, "brightness", defaults.brightness());
        float fieldOfView = decimal(numbers, "fieldOfView", defaults.fieldOfView());
        int distanceInChunks = wholeNumber(numbers, "distanceInChunks", defaults.distanceInChunks());
        LevelViewOptions options = checked("LevelViewOptions", () -> new LevelViewOptions(brightness, fieldOfView, distanceInChunks, Boolean.parseBoolean(smoothLighting)));
        if (width < 1 || width > LevelCamera.MAX_SIZE || height < 1 || height > LevelCamera.MAX_SIZE) {
            throw new RequestFailure("Picture: picture size must be within 1.." + LevelCamera.MAX_SIZE);
        }
        return new PictureRequest(pose, width, height, options);
    }

    private static CameraPose pose(Map<String, BigDecimal> numbers) {
        for (String name : POSE_PARAMETERS) if (!numbers.containsKey(name)) throw new RequestFailure(name + " is required");
        return checked("Camera", () -> new CameraPose(
            numbers.get("x").doubleValue(), numbers.get("y").doubleValue(), numbers.get("z").doubleValue(),
            numbers.get("yaw").floatValue(), numbers.get("pitch").floatValue()
        ));
    }

    private static BigDecimal number(String name, String text) {
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new RequestFailure(name + " must be a number");
        }
    }

    private static float decimal(Map<String, BigDecimal> numbers, String name, float fallback) {
        BigDecimal value = numbers.get(name);
        return value == null ? fallback : value.floatValue();
    }

    private static int wholeNumber(Map<String, BigDecimal> numbers, String name, int fallback) {
        BigDecimal value = numbers.get(name);
        if (value == null) return fallback;
        if (value.stripTrailingZeros().scale() > 0) throw new RequestFailure(value + " is not a whole number");
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            throw new RequestFailure("cannot read " + value + " as int");
        }
    }

    private static <T> T checked(String subject, Supplier<T> construction) {
        try {
            return construction.get();
        } catch (IllegalArgumentException e) {
            throw new RequestFailure(subject + ": " + e.getMessage());
        }
    }
}
