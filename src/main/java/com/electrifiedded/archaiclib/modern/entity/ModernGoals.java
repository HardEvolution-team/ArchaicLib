package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.ai.EntityAIBase;

import java.util.function.BooleanSupplier;

/**
 * MCreator goals with a condition procedure: {@code super.canUse() && Procedure.execute(...)} in both canUse and
 * canContinueToUse. Wraps any 1.12 task (goal or target task) and keeps its mutex bits.
 * <pre>targetTasks.addTask(7, ModernGoals.when(new EntityAINearestAttackableTarget&lt;&gt;(this, EntityPlayer.class, false), () -&gt; !ModernWorld.isDay(world)));</pre>
 */
public final class ModernGoals {
    private ModernGoals() {}

    public static EntityAIBase when(EntityAIBase goal, BooleanSupplier cond) { return new When(goal, cond); }

    public static final class When extends EntityAIBase {
        public final EntityAIBase goal;
        private final BooleanSupplier cond;

        When(EntityAIBase goal, BooleanSupplier cond) {
            this.goal = goal; this.cond = cond;
            setMutexBits(goal.getMutexBits());
        }

        @Override public boolean shouldExecute() { return goal.shouldExecute() && cond.getAsBoolean(); }
        @Override public boolean shouldContinueExecuting() { return goal.shouldContinueExecuting() && cond.getAsBoolean(); }
        @Override public boolean isInterruptible() { return goal.isInterruptible(); }
        @Override public void startExecuting() { goal.startExecuting(); }
        @Override public void resetTask() { goal.resetTask(); }
        @Override public void updateTask() { goal.updateTask(); }
    }
}
