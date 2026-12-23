package jp.yellowmqo.clientfeatures.xaerocaves;

final class CaveRelief {
    private CaveRelief() {}

    static int shade(int rgb, int height, int north, int northwest, int mode, int dimension) {
        if (mode == 0 || north < 0 || northwest < 0) return rgb;
        int vertical = slope(height - north);
        boolean glowing = (rgb & 0xFF000000) == CaveSampler.GLOWING_PIXEL;
        if (mode == 1) {
            if (glowing || vertical == 0) return rgb;
            float factor = vertical > 0 ? 1.15f : 0.85f;
            return scale(rgb, factor, factor, factor);
        }

        int diagonal = slope(height - northwest);
        float direct = directLight(vertical, diagonal, mode);
        float spread = glowing ? 2.0f / 9.0f : 2.0f / 3.0f;
        float lit = glowing ? 1.0f : 0.5f;
        if (direct == 1.0f) lit += spread;
        else if (direct > 0.0f) lit += (float) (Math.ceil(direct * 10.0f) / 10.0f) * spread * 0.88388f;
        float shadow = glowing ? 0.0f : 0.2f;
        // 通常世界とネザーの影色は本家のディメンション設定に合わせます。
        float red = lit + (dimension == 0 ? 0.518f : 1.0f) * shadow;
        float green = lit + (dimension == 0 ? 0.678f : dimension == -1 ? 0.0f : 1.0f) * shadow;
        float blue = lit + (dimension == -1 ? 0.0f : 1.0f) * shadow;
        return scale(rgb, red, green, blue);
    }

    private static float directLight(int vertical, int diagonal, int mode) {
        if (mode == 2) {
            if (vertical < 0) return 0.0f;
            if (vertical == 1 && diagonal == 1) return 1.0f;
            int horizontal = vertical - diagonal;
            return (float) ((1.0 + vertical) / Math.sqrt(2.0 * (1 + vertical * vertical + horizontal * horizontal)));
        }
        if (vertical < 0) return 0.0f;
        if (vertical == 1) return 1.0f;
        return (float) ((1.0 + vertical) / Math.sqrt(2.0 * (1 + vertical * vertical)));
    }

    private static int slope(int difference) {
        return Math.max(-128, Math.min(127, difference));
    }

    private static int scale(int rgb, float red, float green, float blue) {
        return Math.min(255, (int) ((rgb >> 16 & 255) * red)) << 16
                | Math.min(255, (int) ((rgb >> 8 & 255) * green)) << 8
                | Math.min(255, (int) ((rgb & 255) * blue));
    }
}
