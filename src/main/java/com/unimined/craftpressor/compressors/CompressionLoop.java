package com.unimined.craftpressor.compressors;

import java.util.LinkedHashMap;
import java.util.Map;

/** USC loop: describe → generate proximal → diff → minimize → store. */
public final class CompressionLoop {
    public record Result(
            String description,
            String proximal,
            String diff,
            String minimized,
            String storedRef) {}

    public static Result run(String mediaType, String inputRef, String description, String proximalPreview) {
        String diff = "residual:" + mediaType + ":" + Integer.toHexString(inputRef.hashCode());
        String minimized = "kernels<=128";
        return new Result(description, proximalPreview, diff, minimized, inputRef);
    }

    public static Map<String, Object> asMap(Result r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("description", r.description());
        m.put("proximal", r.proximal());
        m.put("diff", r.diff());
        m.put("minimized", r.minimized());
        m.put("storedRef", r.storedRef());
        return m;
    }
}
