package com.oliver.daedalon.block.entity;

import com.oliver.daedalon.block.FountainAssemblyLayout;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBowlModel;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.registry.ModBlockEntities;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import java.util.List;

/** Stores one controlling plinth and the number of automatic bowls above it. */
public final class FountainBasinBlockEntity extends BlockEntity {
    private static final String PLINTH_NBT = "Plinth";
    private static final String BOWL_COUNT_NBT = "BowlCount";
    private static final String LEGACY_COMPONENTS_NBT = "Components";
    private static final String LEGACY_GOTHIC_BOWL_SUFFIX = "_gothic_fountain_bowl";

    // Component writes share the cache-build monitor so an old layout cannot
    // be published under a newly edited component key by a chunk worker.
    private volatile BlockState plinthState;
    private volatile int bowlCount;
    // Publish the complete immutable cache together to render/chunk threads.
    // Retain at most two views of this assembly; they share collision geometry.
    private volatile LayoutCache cachedLayouts;

    public FountainBasinBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.fountainBasin(), pos, state);
    }

    public BlockState plinthState() {
        return plinthState;
    }

    public int bowlCount() {
        return bowlCount;
    }

    public FountainBowlModel.TierCount tierCount() {
        return FountainBowlModel.TierCount.fromBowlCount(bowlCount);
    }

    public List<FountainBowlModel.TierCount> allowedTierCounts() {
        if (plinthState == null) {
            return List.of(FountainBowlModel.TierCount.NONE);
        }
        return FountainBowlModel.TierCount.allowed();
    }

    public boolean hasPlinth() {
        return plinthState != null;
    }

    public boolean isFull() {
        return hasPlinth() && bowlCount >= FountainAssemblyLayout.maximumBowlCount();
    }

    public synchronized AdditionResult addPlinthUse(BlockState requestedState) {
        if (level == null || level.isClientSide
                || !(requestedState.getBlock() instanceof PlinthBlock plinth) || !plinth.supportsFountains()) {
            return AdditionResult.BLOCKED;
        }

        BlockState normalized = FountainAssemblyLayout.normalizePlinth(requestedState);
        BlockState updatedPlinth = plinthState;
        int updatedBowlCount = bowlCount;
        AdditionResult result;
        if (updatedPlinth == null) {
            updatedPlinth = normalized;
            updatedBowlCount = 0;
            result = AdditionResult.PLINTH_ADDED;
        } else {
            if (!updatedPlinth.is(normalized.getBlock())) {
                return AdditionResult.WRONG_PLINTH;
            }
            if (isFull()) {
                return AdditionResult.COMPLETE;
            }
            updatedBowlCount++;
            result = AdditionResult.BOWL_ADDED;
        }

        FountainAssemblyLayout candidateLayout = createLayout(
                getBlockState(),
                updatedPlinth,
                updatedBowlCount
        );
        if (!FountainBasinBlock.canOccupyAssembly(level, worldPosition, candidateLayout)) {
            return AdditionResult.BLOCKED;
        }
        plinthState = updatedPlinth;
        bowlCount = updatedBowlCount;
        changed(candidateLayout);
        return result;
    }

    public synchronized boolean replacePlinth(BlockState state) {
        if (level == null || level.isClientSide || plinthState == null
                || !(state.getBlock() instanceof PlinthBlock plinth) || !plinth.supportsFountains()
                || !plinthState.is(state.getBlock())) {
            return false;
        }
        BlockState normalized = FountainAssemblyLayout.normalizePlinth(state);
        FountainAssemblyLayout candidateLayout = createLayout(
                getBlockState(),
                normalized,
                bowlCount
        );
        if (!FountainBasinBlock.canOccupyAssembly(level, worldPosition, candidateLayout)) {
            return false;
        }
        plinthState = normalized;
        changed(candidateLayout);
        return true;
    }

    public synchronized boolean replaceTierCount(FountainBowlModel.TierCount tierCount) {
        if (level == null || level.isClientSide || plinthState == null || tierCount == null
                || !allowedTierCounts().contains(tierCount)) {
            return false;
        }
        int updatedBowlCount = tierCount.bowlCount();
        if (updatedBowlCount == bowlCount) {
            return true;
        }
        FountainAssemblyLayout candidateLayout = createLayout(
                getBlockState(),
                plinthState,
                updatedBowlCount
        );
        if (!FountainBasinBlock.canOccupyAssembly(level, worldPosition, candidateLayout)) {
            return false;
        }
        bowlCount = updatedBowlCount;
        changed(candidateLayout);
        return true;
    }

    /** Removes one paid plinth step: a bowl first, then the base plinth. */
    public synchronized BlockState removeTopPlinthUse() {
        if (level == null || level.isClientSide || plinthState == null) {
            return null;
        }
        BlockState returned = plinthState;
        if (bowlCount > 0) {
            bowlCount--;
        } else {
            plinthState = null;
        }
        changed();
        return returned;
    }

    /**
     * Validates an imminent basin state edit and keeps its assembled geometry ready for
     * {@link FountainBasinBlock#onStateReplaced}. Repeated validation of the same target
     * state reuses the candidate geometry while still checking the current surroundings.
     */
    public boolean prepareStateChange(BlockGetter blockView, BlockState basinState) {
        if (!(basinState.getBlock() instanceof FountainBasinBlock)
                || !getBlockState().is(basinState.getBlock())) {
            return false;
        }
        FountainAssemblyLayout candidateLayout = layout(basinState);
        if (!FountainBasinBlock.canOccupyAssembly(blockView, worldPosition, candidateLayout)) {
            return false;
        }
        return true;
    }

    public FountainAssemblyLayout layout(BlockState basinState) {
        LayoutCache cache = cachedLayouts;
        if (matchesStructure(cache, basinState)) {
            FountainAssemblyLayout result = cache.select(basinState.getValue(FountainBasinBlock.WATERLOGGED));
            if (result != null) {
                return result;
            }
        }
        return buildMissingLayout(basinState);
    }

    private synchronized FountainAssemblyLayout buildMissingLayout(BlockState state) {
        LayoutCache cache = cachedLayouts;
        boolean filled = state.getValue(FountainBasinBlock.WATERLOGGED);
        if (matchesStructure(cache, state)) {
            FountainAssemblyLayout result = cache.select(filled);
            if (result != null) {
                return result;
            }
            result = cache.select(!filled).withWaterlogged(filled);
            cacheLayout(state, result);
            return result;
        }
        FountainAssemblyLayout result = createLayout(state, plinthState, bowlCount);
        cacheLayout(state, result);
        return result;
    }

    public VoxelShape collisionPartShape(BlockState basinState,
                                         int offsetX,
                                         int offsetY,
                                         int offsetZ) {
        return layout(basinState).collisionPartShape(offsetX, offsetY, offsetZ);
    }

    public VoxelShape outlinePartShape(BlockState basinState,
                                       int offsetX,
                                       int offsetY,
                                       int offsetZ) {
        return layout(basinState).outlinePartShape(offsetX, offsetY, offsetZ);
    }

    @Override
    protected synchronized void saveAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        if (plinthState != null) {
            nbt.put(PLINTH_NBT, NbtUtils.writeBlockState(plinthState));
            nbt.putInt(BOWL_COUNT_NBT, bowlCount);
        }
    }

    @Override
    public synchronized void loadAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        plinthState = null;
        bowlCount = 0;
        if (nbt.contains(PLINTH_NBT, Tag.TAG_COMPOUND)) {
            BlockState state = NbtUtils.readBlockState(
                    BuiltInRegistries.BLOCK.asLookup(),
                    nbt.getCompound(PLINTH_NBT)
            );
            if (state.getBlock() instanceof PlinthBlock plinth && plinth.supportsFountains()) {
                plinthState = FountainAssemblyLayout.normalizePlinth(state);
                bowlCount = Mth.clamp(
                        nbt.getInt(BOWL_COUNT_NBT),
                        0,
                        FountainAssemblyLayout.maximumBowlCount()
                );
            }
        } else {
            readLegacyComponents(nbt.getList(
                    LEGACY_COMPONENTS_NBT,
                    Tag.TAG_COMPOUND
            ));
        }
        invalidateLayout();
        Level currentWorld = level;
        if (currentWorld != null && currentWorld.isClientSide) {
            BlockState state = getBlockState();
            currentWorld.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private void readLegacyComponents(ListTag components) {
        int legacyBowlCount = 0;
        for (int index = 0; index < components.size(); index++) {
            CompoundTag component = components.getCompound(index);
            String name = component.getString("Name");
            if (name.endsWith(LEGACY_GOTHIC_BOWL_SUFFIX)) {
                if (plinthState != null) {
                    legacyBowlCount++;
                }
                continue;
            }
            BlockState state = NbtUtils.readBlockState(
                    BuiltInRegistries.BLOCK.asLookup(),
                    component
            );
            if (state.getBlock() instanceof PlinthBlock plinth && plinth.supportsFountains()) {
                if (plinthState == null) {
                    plinthState = FountainAssemblyLayout.normalizePlinth(state);
                } else {
                    legacyBowlCount++;
                }
            }
        }
        bowlCount = Mth.clamp(
                legacyBowlCount,
                0,
                FountainAssemblyLayout.maximumBowlCount()
        );
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    private void changed() {
        changed(null);
    }

    private void changed(FountainAssemblyLayout validatedLayout) {
        BlockState state = getBlockState();
        if (validatedLayout == null) {
            invalidateLayout();
        } else {
            cacheLayout(state, validatedLayout);
        }
        setChanged();
        Level currentWorld = level;
        if (currentWorld == null) {
            return;
        }
        FountainBasinBlock.refreshAssembly(currentWorld, worldPosition, state);
        currentWorld.sendBlockUpdated(worldPosition, state, state, 3);
    }

    private FountainAssemblyLayout createLayout(BlockState basinState,
                                                BlockState candidatePlinth,
                                                int candidateBowlCount) {
        return FountainAssemblyLayout.create(
                ((FountainBasinBlock) basinState.getBlock()).style(),
                basinState.getValue(FountainBasinBlock.SIZE),
                basinState.getValue(FountainBasinBlock.WATERLOGGED),
                basinState.getValue(FountainBasinBlock.RAISED_BASE),
                candidatePlinth,
                candidateBowlCount
        );
    }

    private boolean matchesStructure(LayoutCache cache, BlockState basinState) {
        return basinState.getBlock() instanceof FountainBasinBlock basinBlock
                && cache != null
                && cache.style() == basinBlock.style()
                && cache.size() == basinState.getValue(FountainBasinBlock.SIZE)
                && cache.raised() == basinState.getValue(FountainBasinBlock.RAISED_BASE)
                && cache.plinth() == plinthState
                && cache.bowlCount() == bowlCount;
    }

    private synchronized void cacheLayout(BlockState state, FountainAssemblyLayout layout) {
        LayoutCache previous = cachedLayouts;
        boolean matches = matchesStructure(previous, state);
        boolean filled = state.getValue(FountainBasinBlock.WATERLOGGED);
        cachedLayouts = new LayoutCache(((FountainBasinBlock) state.getBlock()).style(),
                state.getValue(FountainBasinBlock.SIZE), state.getValue(FountainBasinBlock.RAISED_BASE), plinthState, bowlCount,
                filled ? (matches ? previous.dry() : null) : layout,
                filled ? layout : (matches ? previous.wet() : null));
    }

    private synchronized void invalidateLayout() {
        cachedLayouts = null;
    }

    private record LayoutCache(FountainBasinBlock.Style style, FountainBasinBlock.Size size, boolean raised,
                               BlockState plinth, int bowlCount,
                               FountainAssemblyLayout dry, FountainAssemblyLayout wet) {
        FountainAssemblyLayout select(boolean filled) {
            return filled ? wet : dry;
        }
    }

    public enum AdditionResult {
        PLINTH_ADDED,
        BOWL_ADDED,
        COMPLETE,
        WRONG_PLINTH,
        BLOCKED
    }
}
