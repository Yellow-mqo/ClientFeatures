package jp.yellowmqo.clientfeatures.skin;

import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.entity.Entity;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.SaveHandlerMP;
import net.minecraft.world.storage.MapStorage;

// 保存も通信も行わない、タイトル画面のプレイヤー表示専用のワールドです。
final class PreviewWorld extends World {
    PreviewWorld() {
        super(new SaveHandlerMP(), "DawnCanvasPreview", new WorldProviderSurface(),
            new WorldSettings(0, WorldSettings.GameType.CREATIVE, false, false, WorldType.DEFAULT), new Profiler());
        isRemote = true;
        mapStorage = new MapStorage(null);
        provider.registerWorld(this);
        chunkProvider = createChunkProvider();
    }
    @Override protected IChunkProvider createChunkProvider() { return new ChunkProviderClient(this); }
    @Override protected int func_152379_p() { return 0; }
    @Override public Entity getEntityByID(int id) { return null; }
    @Override public ChunkCoordinates getSpawnPoint() { return new ChunkCoordinates(0, 64, 0); }
    @Override public int getLightBrightnessForSkyBlocks(int x, int y, int z, int minimum) { return 0xF000F0; }
}
