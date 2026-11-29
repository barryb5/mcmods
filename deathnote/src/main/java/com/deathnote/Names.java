package com.deathnote;

import net.minecraft.util.RandomSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class Names {
    private static final List<String> FIRST = load("/deathnote/names/first_names.txt");
    private static final List<String> LAST = load("/deathnote/names/last_names.txt");

    private Names() {
    }

    public static String randomName(RandomSource random) {
        return FIRST.get(random.nextInt(FIRST.size())) + " " + LAST.get(random.nextInt(LAST.size()));
    }

    public static int poolSize() {
        return FIRST.size() * LAST.size();
    }

    private static List<String> load(String path) {
        try (InputStream in = Names.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing name list on the classpath: " + path);
            }

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                List<String> names = reader.lines()
                        .map(String::trim)
                        .filter(line -> !line.isEmpty())
                        .toList();

                if (names.isEmpty()) {
                    throw new IllegalStateException("Name list is empty: " + path);
                }

                return names;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read name list: " + path, e);
        }
    }
}
