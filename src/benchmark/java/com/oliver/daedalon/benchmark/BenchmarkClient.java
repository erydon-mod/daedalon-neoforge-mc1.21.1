package com.oliver.daedalon.benchmark;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardWatchEventKinds;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/** Control and moving-frame observer for the disposable packaged-client showcase. */
@Mod(value = "daedalon_benchmark_client", dist = Dist.CLIENT)
public final class BenchmarkClient {
    public static final String WORLD = "Daedalon Showcase";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ResourceLocation FIXTURE = ResourceLocation.fromNamespaceAndPath("daedalon_bench", "status");
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final int ROUTE_TICKS = 800;
    private static final double ROUTE_LENGTH = 132.0;
    private static final Pose HEAVY = new Pose(120.5, 86, 99.5, 0, 12);
    private static final Pose CONTROL = new Pose(-399.5, 86, -399.5, 0, 12);
    private static final Pose FLIGHT = new Pose(53.5, 85, 90.5, 18, 12);
    private static final BlockPos HEAVY_MARKER = new BlockPos(120, 79, 100);
    private static final BlockPos CONTROL_MARKER = new BlockPos(-400, 79, -400);
    private static BenchmarkClient instance;

    private final ConcurrentLinkedQueue<Path> requests = new ConcurrentLinkedQueue<>();
    private volatile Run active;
    private Path output;
    private Path expectedWorld;
    private boolean registryRecorded;

    public static boolean isDisposable(Path game) {
        return Boolean.getBoolean("daedalon.bench")
                && Files.isRegularFile(game.resolve("DAEDALON_BENCHMARK_DISPOSABLE"));
    }

    public BenchmarkClient() {
        Path game = FabricLoader.getInstance().getGameDir();
        if (!isDisposable(game)) return;
        output = game.resolve("daedalon-benchmark");
        expectedWorld = game.resolve("saves").resolve(WORLD).toAbsolutePath().normalize();
        try {
            Files.createDirectories(output.resolve("results"));
            Path inbox = Files.createDirectories(output.resolve("requests"));
            var watcher = inbox.getFileSystem().newWatchService();
            inbox.register(watcher, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            Thread listener = new Thread(() -> {
                var seen = new HashSet<Path>();
                try (watcher) {
                    do {
                        try (var files = Files.list(inbox)) {
                            files.filter(path -> path.getFileName().toString().matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,47}\\.json"))
                                    .sorted().filter(seen::add).forEach(requests::add);
                        }
                        var key = watcher.take();
                        key.pollEvents();
                        if (!key.reset()) return;
                    } while (true);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (IOException ex) {
                    System.err.println("[Daedalon benchmark] Request listener failed: " + ex);
                }
            }, "Daedalon benchmark requests");
            listener.setDaemon(true);
            listener.start();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to initialize disposable benchmark", ex);
        }
        instance = this;
        ServerTickEvents.END_SERVER_TICK.register(this::serverTick);
    }

    public static void completedFrame(Minecraft client) {
        if (instance == null) return;
        try {
            instance.afterFrame(client, System.nanoTime());
        } catch (Exception ex) {
            Run run = instance.active;
            if (run != null) {
                try { instance.finish(run, "INVALID", ex.toString()); }
                catch (IOException outputError) { ex.addSuppressed(outputError); }
            }
            System.err.println("[Daedalon benchmark] " + ex);
        }
    }

    public static void interrupted() {
        if (instance == null) return;
        Run run = instance.active;
        if (run != null && run.moving) run.interrupted = true;
    }

    private void afterFrame(Minecraft client, long now) throws IOException {
        Run run = active;
        if (run == null) {
            Path file = requests.poll();
            if (file != null) accept(file, client);
            return;
        }
        if (now - run.started > 1200 * SECOND || run.serverError != null) {
            finish(run, "INVALID", run.serverError != null ? run.serverError : "World or camera readiness timed out");
            return;
        }
        if (!run.moving && now >= run.nextProgress) {
            run.nextProgress = now + 5 * SECOND;
            run.observe(client);
            publish(run.directory.resolve("status.json"), run.status("WAITING", "Waiting for verified showcase, terrain and camera"));
        }
        if (client.player == null || client.level == null || client.getSingleplayerServer() == null) return;
        if (client.level.dimension() != Level.OVERWORLD
                || !expectedWorld.equals(client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize())) {
            finish(run, "INVALID", "Wrong integrated world or dimension");
            return;
        }
        if (run.server == null) {
            if (!registryRecorded) {
                var ids = BuiltInRegistries.BLOCK.keySet().stream().filter(id -> id.getNamespace().equals("daedalon"))
                        .map(ResourceLocation::toString).sorted().toList();
                publish(output.resolve("registry-ids.json"), ids);
                registryRecorded = true;
            }
            run.playerId = client.player.getUUID();
            run.server = client.getSingleplayerServer();
        }
        if (run.server != client.getSingleplayerServer()) {
            finish(run, "INVALID", "Integrated server changed");
            return;
        }
        boolean rendering = client.screen == null && client.getOverlay() == null && !client.isPaused()
                && !client.noRender && client.getCameraEntity() == client.player
                && client.options.getCameraType().isFirstPerson();
        int width = client.getWindow().getWidth();
        int height = client.getWindow().getHeight();

        if (!run.moving) {
            if (!run.positioned || !rendering || !run.pose.matches(client.player, run.pose.x)
                    || !client.level.getBlockState(run.marker).is(Blocks.POLISHED_ANDESITE)
                    || client.levelRenderer.countRenderedSections() <= 0
                    || !client.levelRenderer.hasRenderedAllSections()
                    || (run.flight && !client.isWindowActive())) {
                run.stableSince = 0;
                return;
            }
            if (run.stableSince == 0) run.stableSince = now;
            if (now - run.stableSince < 5 * SECOND) return;
            run.observe(client);
            if (!run.flight) {
                if (run.subject != null) {
                    var block = client.level.getBlockState(run.subject.position);
                    run.subjectState = block.toString();
                    if (!BuiltInRegistries.BLOCK.getKey(block.getBlock()).equals(run.subject.block)) {
                        finish(run, "INVALID", "The requested exhibit is missing at its saved position");
                        return;
                    }
                }
                screenshot(client, run);
                finish(run, "COMPLETE", "Fixture and client camera verified");
                return;
            }
            run.width = width;
            run.height = height;
            run.previous = now;
            run.moving = true;
            return;
        }
        double x = client.player.getX();
        if (!rendering || run.interrupted || !client.isWindowActive()
                || width != run.width || height != run.height || !FLIGHT.matches(client.player, x)
                || x < run.lastX - 0.025 || x < FLIGHT.x - 0.025 || x > FLIGHT.x + ROUTE_LENGTH + 0.025) {
            finish(run, "INVALID", "Focus, world rendering, framebuffer or scripted camera changed");
            return;
        }
        if (run.count == run.deltas.length || now <= run.previous) {
            finish(run, "INVALID", "Frame buffer overflow or non-monotonic clock");
            return;
        }
        run.deltas[run.count++] = now - run.previous;
        run.previous = now;
        run.lastX = x;
        int chunk = Mth.floor(x) >> 4;
        run.chunks |= 1 << (chunk - (Mth.floor(FLIGHT.x) >> 4));
        if (run.sent == ROUTE_TICKS && Math.abs(x - FLIGHT.x - ROUTE_LENGTH) < 0.025) {
            if (Integer.bitCount(run.chunks) != 9 || run.count < 20) {
                finish(run, "INVALID", "Insufficient rendered route coverage");
                return;
            }
            try (var writer = Files.newBufferedWriter(run.directory.resolve("frames.csv"))) {
                writer.write("frame_index,frame_ms\n");
                for (int i = 0; i < run.count; i++) {
                    writer.write(i + "," + run.deltas[i] / 1_000_000.0 + "\n");
                }
            }
            screenshot(client, run);
            run.observe(client);
            finish(run, "COMPLETE", "Rendered the complete scripted flight");
        }
    }

    private void accept(Path request, Minecraft client) throws IOException {
        String filename = request.getFileName().toString();
        String id = filename.substring(0, filename.length() - 5);
        Path dir = output.resolve("results").resolve(id);
        if (Files.exists(dir)) return;
        Files.createDirectory(dir);
        try {
            var data = JsonParser.parseString(Files.readString(request)).getAsJsonObject();
            if (!id.equals(data.get("id").getAsString())) throw new IllegalArgumentException("Request ID mismatch");
            String action = data.get("action").getAsString();
            if (action.equals("quit")) {
                publish(dir.resolve("status.json"), Map.of("id", id, "state", "COMPLETE", "reason", "Closing benchmark client"));
                client.stop();
                return;
            }
            if (action.equals("shaders")) {
                if (client.getSingleplayerServer() == null || !expectedWorld.equals(client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize())) {
                    throw new IllegalArgumentException("Shader comparisons require the disposable world");
                }
                boolean enabled = data.get("enabled").getAsBoolean();
                if (!FabricLoader.getInstance().isModLoaded("iris")) throw new IllegalArgumentException("Iris is absent");
                IrisState.apply(enabled);
                boolean activePack = IrisState.active();
                if (activePack != enabled) throw new IllegalArgumentException("Iris did not enter the requested mode");
                publish(dir.resolve("status.json"), Map.of("id", id, "state", "COMPLETE", "shadersActive", activePack,
                        "shaderPack", IrisState.packName()));
                return;
            }
            boolean flight = action.equals("flight");
            if (!flight && !action.equals("pose")) throw new IllegalArgumentException("Unknown action");
            String scene = flight ? "flight" : data.get("scene").getAsString();
            Exhibit subject = "detail".equals(scene) ? Exhibit.read(data) : null;
            Pose pose = switch (scene) {
                case "detail" -> subject.camera;
                case "control" -> CONTROL;
                case "heavy" -> HEAVY;
                case "flight" -> FLIGHT;
                default -> throw new IllegalArgumentException("Unknown scene");
            };
            Run run = new Run(id, dir, pose, flight, subject);
            Files.copy(request, dir.resolve("request.json"));
            publish(dir.resolve("status.json"), run.status("WAITING", "Waiting for verified showcase, terrain and camera"));
            active = run;
        } catch (RuntimeException ex) {
            publish(dir.resolve("status.json"), Map.of("id", id, "state", "INVALID", "reason", ex.toString()));
        }
    }

    private void serverTick(MinecraftServer server) {
        Run run = active;
        if (run == null || run.server != server) return;
        try {
            if (!run.positioned) {
                if (server.getTickCount() % 10 != 0) return;
                var audit = server.getCommandStorage().get(FIXTURE);
                String state = audit.getString("state");
                run.fixtureState = state;
                if (state.equals("failed") || state.equals("invalid")) {
                    run.serverError = "Fixture reported " + state + ": " + audit;
                    return;
                }
                if (!state.equals("ready")) return;
                int verified = audit.getInt("verified");
                if (verified == 0 || verified != audit.getInt("expected")) {
                    run.serverError = "Fixture verification counts differ";
                    return;
                }
                var player = server.getPlayerList().getPlayer(run.playerId);
                if (player == null) return;
                player.setGameMode(GameType.SPECTATOR);
                Pose pose = run.pose;
                player.teleportTo(server.overworld(), pose.x, pose.y, pose.z, pose.yaw, pose.pitch);
                run.verified = verified;
                run.positioned = true;
            } else if (run.moving && run.sent < ROUTE_TICKS) {
                var player = server.getPlayerList().getPlayer(run.playerId);
                if (player == null) {
                    run.serverError = "Integrated server lost flight player";
                    return;
                }
                int step = run.sent + 1;
                player.connection.teleport(FLIGHT.x + ROUTE_LENGTH * step / ROUTE_TICKS,
                        FLIGHT.y, FLIGHT.z, FLIGHT.yaw, FLIGHT.pitch);
                run.sent = step;
            }
        } catch (RuntimeException ex) {
            run.serverError = ex.toString();
        }
    }

    private static void screenshot(Minecraft client, Run run) throws IOException {
        try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            image.writeToFile(run.directory.resolve("scene.png"));
        }
    }

    private void finish(Run run, String state, String reason) throws IOException {
        active = null;
        publish(run.directory.resolve("status.json"), run.status(state, reason));
    }

    private static void publish(Path target, Object data) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".writing");
        Files.writeString(temp, JSON.toJson(data));
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static final class IrisState {
        static boolean active() { return net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse(); }
        static String packName() { return net.irisshaders.iris.Iris.getCurrentPackName(); }
        static void apply(boolean enabled) {
            net.irisshaders.iris.api.v0.IrisApi.getInstance().getConfig().setShadersEnabledAndApply(enabled);
        }
    }

    private record Pose(double x, double y, double z, float yaw, float pitch) {
        boolean matches(LocalPlayer player, double targetX) {
            return Math.abs(player.getX() - targetX) < 0.025 && Math.abs(player.getY() - y) < 0.025
                    && Math.abs(player.getZ() - z) < 0.025 && Math.abs(Mth.wrapDegrees(player.getYRot() - yaw)) < 0.1
                    && Math.abs(player.getXRot() - pitch) < 0.1;
        }
    }

    /** A close-up in the disposable gallery, tied to an actual registered block and location. */
    private record Exhibit(BlockPos position, ResourceLocation block, Pose camera) {
        static Exhibit read(JsonObject request) {
            var position = request.getAsJsonArray("position");
            var camera = request.getAsJsonArray("camera");
            if (position.size() != 3 || camera.size() != 5) throw new IllegalArgumentException("Invalid exhibit coordinates");
            var pos = new BlockPos(position.get(0).getAsInt(), position.get(1).getAsInt(), position.get(2).getAsInt());
            var id = ResourceLocation.tryParse(request.get("block").getAsString());
            if (id == null || !id.getNamespace().equals("daedalon") || !BuiltInRegistries.BLOCK.containsKey(id)) {
                throw new IllegalArgumentException("Unknown Daedalon exhibit");
            }
            var pose = new Pose(camera.get(0).getAsDouble(), camera.get(1).getAsDouble(), camera.get(2).getAsDouble(),
                    camera.get(3).getAsFloat(), camera.get(4).getAsFloat());
            if (!(Math.abs(pose.x - pos.getX()) <= 16 && Math.abs(pose.y - pos.getY()) <= 16
                    && Math.abs(pose.z - pos.getZ()) <= 16 && Float.isFinite(pose.yaw) && Math.abs(pose.pitch) <= 90)) {
                throw new IllegalArgumentException("Camera must be near its exhibit");
            }
            return new Exhibit(pos, id, pose);
        }
    }

    private static final class Run {
        final String id;
        final Path directory;
        final Pose pose;
        final BlockPos marker;
        final boolean flight;
        final Exhibit subject;
        String subjectState = "";
        final long[] deltas;
        final long started = System.nanoTime();
        volatile MinecraftServer server;
        UUID playerId;
        volatile boolean positioned, moving, interrupted;
        volatile int sent;
        volatile String serverError;
        volatile String fixtureState = "";
        Map<String, Object> observed = Map.of();
        int verified, width, height, count, chunks;
        long stableSince, previous, nextProgress;
        double lastX = FLIGHT.x;

        Run(String id, Path directory, Pose pose, boolean flight, Exhibit subject) {
            this.subject = subject;
            this.id = id;
            this.directory = directory;
            this.pose = pose;
            this.marker = pose == CONTROL ? CONTROL_MARKER : HEAVY_MARKER;
            this.flight = flight;
            this.deltas = flight ? new long[500_000] : null;
        }

        Map<String, Object> status(String state, String reason) {
            return Map.ofEntries(Map.entry("id", id), Map.entry("state", state), Map.entry("reason", reason),
                    Map.entry("intervals", count), Map.entry("verified", verified),
                    Map.entry("runtime", observed), Map.entry("fixtureState", fixtureState),
                    Map.entry("routeTicks", sent), Map.entry("seenChunkColumns", Integer.bitCount(chunks)),
                    Map.entry("startPlayerPose", List.of(pose.x, pose.y, pose.z, pose.yaw, pose.pitch)),
                    Map.entry("endX", flight ? lastX : pose.x), Map.entry("subjectState", subjectState));
        }

        void observe(Minecraft client) {
            var player = client.player;
            observed = Map.ofEntries(Map.entry("focused", client.isWindowActive()),
                    Map.entry("framebuffer", List.of(client.getWindow().getWidth(), client.getWindow().getHeight())),
                    Map.entry("screen", client.screen == null ? "" : client.screen.getClass().getName()),
                    Map.entry("overlay", client.getOverlay() == null ? "" : client.getOverlay().getClass().getName()),
                    Map.entry("shadersActive", FabricLoader.getInstance().isModLoaded("iris") && IrisState.active()),
                    Map.entry("shaderPack", FabricLoader.getInstance().isModLoaded("iris") ? IrisState.packName() : ""),
                    Map.entry("world", client.level == null ? "" : client.level.dimension().location().toString()),
                    Map.entry("terrainComplete", client.level != null && client.levelRenderer.hasRenderedAllSections()),
                    Map.entry("fixtureMarker", client.level != null && client.level.getBlockState(marker).is(Blocks.POLISHED_ANDESITE)),
                    Map.entry("playerPose", player == null ? List.of() : List.of(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot())));
        }
    }
}
