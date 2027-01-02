package git.artdeell.mojo.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.game.platform.Platform;
import git.artdeell.mojo.game.platform.cursor.CursorShape;
import git.artdeell.mojo.game.platform.cursor.CursorUtils;
import git.artdeell.mojo.game.platform.cursor.PlatformCursor;
import git.artdeell.mojo.game.platform.cursor.PlatformCursorImplementor;


/**
 * A view that draws the platform cursor on the screen
 */
public class GameCursorView extends View implements PlatformCursorImplementor {
    private final Paint customCursorPaint = new Paint();
    private final PlatformCursor defaultCursor;
    private boolean noDraw = false;
    private float mouseScale = 1f;

    public GameCursorView(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public GameCursorView(Context context) {
        this(context, null);
    }

    public GameCursorView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public GameCursorView(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        customCursorPaint.setFilterBitmap(true);
        defaultCursor = CursorUtils.load(context, CursorShape.ARROW);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        drawCursor(canvas);
    }

    /** Draws the cursor in the coordinates of the game view, also used by the screen recorder */
    public void drawCursor(@NonNull Canvas canvas) {
        if (noDraw) return;
        // Scale coordinates back to the full unresized screen size
        int dx = (int) (Platform.cursorX * ((GameView)getParent()).cursorRatioX);
        int dy = (int) (Platform.cursorY * ((GameView)getParent()).cursorRatioY);
        canvas.translate(dx, dy);
        PlatformCursor cursor = Platform.getCursor();
        if (cursor == null) cursor = defaultCursor;
        float scale = Tools.dpToPx(24) * mouseScale / cursor.bitmap.getWidth();
        canvas.scale(scale, scale);
        canvas.drawBitmap(cursor.bitmap, -cursor.hotX, -cursor.hotY, customCursorPaint);
    }

    @Override
    public void onCursorPosition() {
        if (!noDraw) post(this::invalidate);
    }

    @Override
    public void onCursorChanged() {
        post(this::invalidate);
    }

    @Override
    public void onGrabState(boolean isGrabbing) {
        noDraw = isGrabbing;
        invalidate();
    }

    @Override
    public Context getImplementorContext() {
        return getContext();
    }

    public void setCursorScale(float scale) {
        this.mouseScale = scale;
    }
}
