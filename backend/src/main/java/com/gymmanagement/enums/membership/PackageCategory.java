package com.gymmanagement.enums.membership;

import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.training.RoomType;
import java.util.List;

public enum PackageCategory {
    STANDARD(true, null, RoomType.GYM_FLOOR, RoomType.YOGA, RoomType.CYCLING, RoomType.BOXING, RoomType.OTHER),
    PREMIUM(true, TrainerLevel.PREMIUM, RoomType.GYM_FLOOR, RoomType.YOGA, RoomType.CYCLING,
            RoomType.BOXING, RoomType.OTHER, RoomType.PT_VIP),
    SELF(false, null, RoomType.GYM_FLOOR),
    BASIC(false, TrainerLevel.STANDARD, RoomType.GYM_FLOOR),
    SILVER(true, TrainerLevel.STANDARD, RoomType.GYM_FLOOR, RoomType.YOGA, RoomType.CYCLING, RoomType.SAUNA),
    GOLD(true, TrainerLevel.ADVANCED, RoomType.GYM_FLOOR, RoomType.YOGA, RoomType.CYCLING, RoomType.SAUNA, RoomType.BOXING),
    DIAMOND(true, TrainerLevel.PREMIUM, RoomType.values()),
    PT_ONLY(false, TrainerLevel.PREMIUM, RoomType.GYM_FLOOR, RoomType.YOGA, RoomType.CYCLING, RoomType.BOXING, RoomType.PT_VIP);

    // SELF is the self-training Basic plan. The original BASIC included access to selected trainers.
    public static final List<PackageCategory> CATALOG = List.of(SELF, STANDARD, PREMIUM, PT_ONLY);

    private final boolean groups;
    private final TrainerLevel maxLevel;
    private final List<RoomType> rooms;

    PackageCategory(boolean groups, TrainerLevel maxLevel, RoomType... rooms) {
        this.groups = groups;
        this.maxLevel = maxLevel;
        this.rooms = List.of(rooms);
    }

    public boolean allowsGroups() { return groups; }
    public List<RoomType> rooms() { return rooms; }
    public boolean allowsTrainer(TrainerLevel level) {
        return maxLevel != null && level != null && level.ordinal() <= maxLevel.ordinal();
    }

    public boolean permits(RoomType type, boolean personal, TrainerLevel level) {
        if (type == null || type == RoomType.SAUNA || !rooms.contains(type)) return false;
        return personal ? allowsTrainer(level) : groups;
    }
}
