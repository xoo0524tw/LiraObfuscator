package net.allenpixel.obfuscator;

/** Product identity shared by command-line and Swing entry points. */
public final class ProductInfo {
    public static final String NAME = "Lira";
    public static final String VERSION = version();
    public static final String WEBSITE = "www.allenpixel.com";

    private ProductInfo() {}

    private static String version() {
        String version = ProductInfo.class.getPackage().getImplementationVersion();
        return version != null ? version : "development";
    }

    public static java.awt.Image createIcon() {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new java.awt.Color(40, 76, 126));
            graphics.fillRoundRect(0, 0, 32, 32, 8, 8);
            graphics.setColor(java.awt.Color.WHITE);
            graphics.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 25));
            graphics.drawString("L", 8, 25);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
