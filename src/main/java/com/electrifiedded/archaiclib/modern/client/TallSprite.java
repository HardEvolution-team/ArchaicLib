/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.renderer.texture.PngSizeInfo;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * A sprite that is not square: 1.12 refuses those, 1.13+ does not. In the atlas it is a square with the picture repeated
 * along its short side: the 1.12 stitcher would give a tall sprite a wide place, and its neighbours would paint over it.
 */
public final class TallSprite extends TextureAtlasSprite {
    private int w, h;
    public TallSprite(String name) { super(name); }

    @Override
    public void loadSprite(PngSizeInfo size, boolean animated) throws java.io.IOException {
        super.loadSprite(size, true);
        w = size.pngWidth;
        h = size.pngHeight;
        if (!animated) width = height = Math.max(w, h);
    }

    @Override
    public void loadSpriteFrames(net.minecraft.client.resources.IResource r, int mipmaps) throws java.io.IOException {
        super.loadSpriteFrames(r, mipmaps);
        if (hasAnimationMetadata() || w == h) return;
        int[][] levels = framesTextureData.get(0);
        int[] from = levels[0], to = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) to[y * width + x] = from[y % h * w + x % w];
        levels[0] = to;
    }
}
