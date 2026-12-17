package android.graphics;

import java.awt.geom.AffineTransform;

/** Desktop version of android.graphics.Matrix, backed by a Java2D AffineTransform. */
public class Matrix {
    private final AffineTransform transform = new AffineTransform();

    public Matrix() {}

    public Matrix(Matrix src) {
        if (src != null) transform.setTransform(src.transform);
    }

    /** Java2D view of this matrix (desktop only). */
    public AffineTransform getTransform() {
        return new AffineTransform(transform);
    }

    public boolean isIdentity() {
        return transform.isIdentity();
    }

    public void reset() {
        transform.setToIdentity();
    }

    public void set(Matrix src) {
        if (src == null) reset(); else transform.setTransform(src.transform);
    }

    public void setTranslate(float dx, float dy) {
        transform.setToTranslation(dx, dy);
    }

    public void setScale(float sx, float sy) {
        transform.setToScale(sx, sy);
    }

    public void setScale(float sx, float sy, float px, float py) {
        transform.setToIdentity();
        transform.translate(px, py);
        transform.scale(sx, sy);
        transform.translate(-px, -py);
    }

    public void setRotate(float degrees) {
        transform.setToRotation(Math.toRadians(degrees));
    }

    public void setRotate(float degrees, float px, float py) {
        transform.setToRotation(Math.toRadians(degrees), px, py);
    }

    // Android "pre" = M' = M * op (applied first); "post" = M' = op * M (applied last).
    public boolean preTranslate(float dx, float dy) {
        transform.translate(dx, dy);
        return true;
    }

    public boolean preScale(float sx, float sy) {
        transform.scale(sx, sy);
        return true;
    }

    public boolean preRotate(float degrees) {
        transform.rotate(Math.toRadians(degrees));
        return true;
    }

    public boolean postTranslate(float dx, float dy) {
        return post(AffineTransform.getTranslateInstance(dx, dy));
    }

    public boolean postScale(float sx, float sy) {
        return post(AffineTransform.getScaleInstance(sx, sy));
    }

    public boolean postRotate(float degrees) {
        return post(AffineTransform.getRotateInstance(Math.toRadians(degrees)));
    }

    public boolean postRotate(float degrees, float px, float py) {
        return post(AffineTransform.getRotateInstance(Math.toRadians(degrees), px, py));
    }

    public boolean postConcat(Matrix other) {
        return post(other.transform);
    }

    private boolean post(AffineTransform op) {
        transform.preConcatenate(op);
        return true;
    }
}
