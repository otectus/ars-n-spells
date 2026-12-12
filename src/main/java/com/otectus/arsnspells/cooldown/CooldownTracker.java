package com.otectus.arsnspells.cooldown;

public class CooldownTracker {
    private volatile long[] cooldownEndTicks = new long[CooldownCategory.values().length];

    public synchronized void setLastCastTime(CooldownCategory category, long cooldownEndTick) {
        long[] updated = cooldownEndTicks.clone();
        updated[category.ordinal()] = cooldownEndTick;
        cooldownEndTicks = updated;
    }

    public synchronized void replace(long[] snapshot) {
        if (snapshot.length != cooldownEndTicks.length) throw new IllegalArgumentException("Incomplete cooldown snapshot");
        cooldownEndTicks = snapshot.clone();
    }

    public void clear() {
        replace(new long[CooldownCategory.values().length]);
    }

    public long getLastCastTime(CooldownCategory category) {
        return cooldownEndTicks[category.ordinal()];
    }

    public boolean isOnCooldown(CooldownCategory category, long currentTime) {
        return currentTime < getLastCastTime(category);
    }
}
