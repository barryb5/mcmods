package com.deathnote;

import java.util.Locale;
import java.util.Objects;

public class Execution {
    String target;
    Method method;
    int executionTick;
    boolean executed;

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Execution other)) {
            return false;
        }
        // executionTick is deliberately excluded: re-writing the same name should not
        // queue a second death just because the deadline moved.
        return method == other.method && target.equalsIgnoreCase(other.target);
    }

    @Override
    public int hashCode() {
        return Objects.hash(target.toLowerCase(Locale.ROOT), method);
    }

    public Execution(String target, Method method, int executionTick) {
        this.target = target;
        this.method = method;
        this.executionTick = executionTick;
        this.executed = false;
    }

    @Override
    public String toString() {
        return target + " marked for death by " + method.toString() + " in " + executionTick + " ticks";
    }
}
