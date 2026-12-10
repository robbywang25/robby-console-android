package wang.robby.console.android;

/** Pure geometry for ImageDecoder's oriented, scaled coordinates. */
final class AvatarDecodePlan {
    static final int OUTPUT_SIZE = 512;
    static final int MAX_DECODE_SIDE = OUTPUT_SIZE * 2;
    final int targetWidth, targetHeight, left, top, right, bottom;

    private AvatarDecodePlan(int width, int height, int left, int top, int right, int bottom) {
        this.targetWidth = width;
        this.targetHeight = height;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    static AvatarDecodePlan forImage(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid image dimensions");
        int shortSide = Math.min(width, height);
        if (shortSide > MAX_DECODE_SIDE) {
            float scale = MAX_DECODE_SIDE / (float) shortSide;
            width = Math.max(1, Math.round(width * scale));
            height = Math.max(1, Math.round(height * scale));
        }
        int side = Math.min(width, height);
        int left = (width - side) / 2, top = (height - side) / 2;
        return new AvatarDecodePlan(width, height, left, top, left + side, top + side);
    }
}
