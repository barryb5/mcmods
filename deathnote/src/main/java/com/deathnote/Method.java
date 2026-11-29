package com.deathnote;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public enum Method {
    BURNING("burn", "burning", "fire"),
    LIGHTNING("lightning", "bolt", "smite"),
    EXPLOSION("explosion", "explode", "explodes"),
    DROWNING("drowning", "drowns", "drown"),
    CRUSH("crush", "squish", "anvil"),
    HEART_ATTACK("heartattack", "heart", "death", "die"),
    NUKE("nuke", "nuked", "nukes");

    private final List<String> descriptions;

    Method(String... descriptions) {
        this.descriptions = Arrays.asList(descriptions);
    }

    public boolean matchDescription(String description) {
        return descriptions.contains(description.toLowerCase(Locale.ROOT));
    }

    public static Method matchDescriptions(String description) {
        for (Method method : values()) {
            if (method.matchDescription(description)) {
                return method;
            }
        }
        return null;
    }

    public String getDescription() {
        return descriptions.getFirst();
    }
}
