package com.hatopigeon.cubictimer.utils;

import android.content.Context;
import androidx.core.graphics.ColorUtils;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.StyleRes;
import androidx.annotation.StyleableRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import android.text.style.ImageSpan;
import android.util.TypedValue;

import com.afollestad.materialdialogs.DialogAction;
import com.afollestad.materialdialogs.MaterialDialog;
import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.items.Theme;

/**
 * Utility class to make themeing easier.
 */
public final class ThemeUtils {

    public static final String THEME_INDIGO      = "indigo";
    public static final String THEME_PURPLE      = "purple";
    public static final String THEME_TEAL        = "teal";
    public static final String THEME_PINK        = "pink";
    public static final String THEME_RED         = "red";
    public static final String THEME_BROWN       = "brown";
    public static final String THEME_BLUE        = "blue";
    public static final String THEME_CYAN        = "cyan";
    public static final String THEME_LIGHT_BLUE  = "light_blue";
    public static final String THEME_BLACK       = "black";
    public static final String THEME_ORANGE      = "orange";
    public static final String THEME_GREEN       = "green";
    public static final String THEME_LIGHT_GREEN = "light_green";
    public static final String THEME_DEEPPURPLE  = "deeppurple";
    public static final String THEME_BLUEGRAY    = "bluegray";
    public static final String THEME_WHITE       = "white";
    public static final String THEME_YELLOW      = "yellow";
    public static final String THEME_WHITE_GREEN = "white_green";
    public static final String THEME_DAWN        = "dawn";
    public static final String THEME_BLUY_GRAY   = "bluy_gray";
    public static final String THEME_TURTLY_SEA  = "turtly_sea";
    public static final String THEME_PIXIE_FALLS = "pixie_falls";
    public static final String THEME_WANDERING_DUSK = "wandering_dusk";
    public static final String THEME_SPOTTY_GUY = "spotty_guy";


    public static final String TEXT_DEFAULT   = "default";
    public static final String TEXT_PESSOA    = "pessoa";
    public static final String TEXT_BURGESS   = "burgess";
    public static final String TEXT_LOU       = "lou";
    public static final String TEXT_BOWIE     = "bowie";
    public static final String TEXT_BRIE      = "brie";
    public static final String TEXT_MATSSON   = "matsson";
    public static final String TEXT_ISAKOV    = "isakov";
    public static final String TEXT_ADAMS     = "adams";
    public static final String TEXT_IRWIN     = "irwin";
    public static final String TEXT_TARKOVSKY = "tarkovsky";
    public static final String TEXT_EBERT     = "ebert";
    public static final String TEXT_TOLKIEN   = "tolkien";
    public static final String TEXT_ASIMOV    = "asimov";
    public static final String TEXT_KUBRICK   = "kubrick";

    /**
     * Private constructor to prevent instantiation of this utility class.
     */
    private ThemeUtils() {
    }

    /**
     * Gets the user's preferred theme. This is the theme that has been selected and saved to the
     * settings (or the default theme); it is not necessarily the same as the theme that is
     * currently applied to the user interface.
     *
     * @return The user's chosen preferred theme.
     */
    public static int getPreferredTheme() {
        return getThemeStyleRes(Prefs.getString(R.string.pk_theme, "pixie_falls"));
    }

    /** A text colour needs at least this contrast against the theme background to be offered and used. */
    public static final double MIN_TEXT_CONTRAST = 2.5;

    /**
     * Contrast of a text colour style (one of the "Text colour" choices) against the background of a theme.
     * The worse of the two gradient ends counts, because the timer text sits on both.
     *
     * @param themeRes     the theme the text will be drawn on
     * @param textStyleRes the text style (its colorTimerText)
     * @return contrast ratio, 1 (invisible) to 21
     */
    public static double textStyleContrast(Context context, @StyleRes int themeRes, @StyleRes int textStyleRes) {
        int start = fetchStyleableAttr(context, themeRes, R.styleable.BaseTwistyTheme,
                R.styleable.BaseTwistyTheme_colorMainGradientStart, R.attr.colorMainGradientStart);
        int end = fetchStyleableAttr(context, themeRes, R.styleable.BaseTwistyTheme,
                R.styleable.BaseTwistyTheme_colorMainGradientEnd, R.attr.colorMainGradientEnd);
        int text = fetchStyleableAttr(context, textStyleRes, R.styleable.BaseTwistyTheme,
                R.styleable.BaseTwistyTheme_colorTimerText, R.attr.colorTimerText);
        start = ColorUtils.setAlphaComponent(start, 255);
        end = ColorUtils.setAlphaComponent(end, 255);
        return Math.min(ColorUtils.calculateContrast(text, start), ColorUtils.calculateContrast(text, end));
    }

    /** True if the text colour can be read on the theme (the default text colour of a theme always can). */
    public static boolean isTextStyleReadable(Context context, @StyleRes int themeRes, @StyleRes int textStyleRes) {
        return textStyleContrast(context, themeRes, textStyleRes) >= MIN_TEXT_CONTRAST;
    }

    public static int getPreferredTextStyle() {
        return getThemeStyleRes(Prefs.getString(R.string.pk_text_style, "default"));
    }

    public static int getThemeStyleRes(String theme) {
        switch (theme) {
            default:
            case THEME_INDIGO:
                return R.style.DefaultTheme;
            case THEME_PURPLE:
                return R.style.PurpleTheme;
            case THEME_TEAL:
                return R.style.TealTheme;
            case THEME_PINK:
                return R.style.PinkTheme;
            case THEME_RED:
                return R.style.RedTheme;
            case THEME_BROWN:
                return R.style.BrownTheme;
            case THEME_BLUE:
                return R.style.BlueTheme;
            case THEME_CYAN:
                return R.style.CyanTheme;
            case THEME_LIGHT_BLUE:
                return R.style.LightBlueTheme;
            case THEME_BLACK:
                return R.style.BlackTheme;
            case THEME_ORANGE:
                return R.style.OrangeTheme;
            case THEME_GREEN:
                return R.style.GreenTheme;
            case THEME_LIGHT_GREEN:
                return R.style.LightGreenTheme;
            case THEME_DEEPPURPLE:
                return R.style.DeepPurpleTheme;
            case THEME_BLUEGRAY:
                return R.style.BlueGrayTheme;
            case THEME_WHITE:
                return R.style.WhiteTheme;
            case THEME_YELLOW:
                return R.style.YellowTheme;
            case THEME_WHITE_GREEN:
                return R.style.WhiteGreenTheme;
            case THEME_DAWN:
                return R.style.DawnTheme;
            case THEME_BLUY_GRAY:
                return R.style.BluyGray;
            case THEME_TURTLY_SEA:
                return R.style.TurtlySea;
            case THEME_PIXIE_FALLS:
                return R.style.PixieFalls;
            case THEME_WANDERING_DUSK:
                return R.style.WanderingDusk;
            case THEME_SPOTTY_GUY:
                return R.style.SpottyGuy;
            case TEXT_DEFAULT:
                return getPreferredTheme();
            case TEXT_PESSOA:
                return R.style.TextStylePessoa;
            case TEXT_BURGESS:
                return R.style.TextStyleBurgess;
            case TEXT_LOU:
                return R.style.TextStyleLou;
            case TEXT_BOWIE:
                return R.style.TextStyleBowie;
            case TEXT_BRIE:
                return R.style.TextStyleBrie;
            case TEXT_MATSSON:
                return R.style.TextStyleMatsson;
            case TEXT_ISAKOV:
                return R.style.TextStyleIsakov;
            case TEXT_ADAMS:
                return R.style.TextStyleAdams;
            case TEXT_IRWIN:
                return R.style.TextStyleIrwin;
            case TEXT_TARKOVSKY:
                return R.style.TextStyleTarkovsky;
            case TEXT_EBERT:
                return R.style.TextStyleEbert;
            case TEXT_TOLKIEN:
                return R.style.TextStyleTolkien;
            case TEXT_ASIMOV:
                return R.style.TextStyleAsimov;
            case TEXT_KUBRICK:
                return R.style.TextStyleKubrick;
        }
    }

    /**
     * Used to populate theme select dialogs.
     *
     * @return an array containing all available themes
     */
    public static Theme[] getAllThemes() {
        Theme[] themes = {
                new Theme(THEME_INDIGO, "Hazy Blues"),
                new Theme(THEME_GREEN, "What... Green?"),
                new Theme(THEME_SPOTTY_GUY, "Spotty Guy"),
                new Theme(THEME_BLACK, "Simply Black"),
                new Theme(THEME_WHITE, "Simply White"),
                new Theme(THEME_YELLOW, "Notably Yellow"),
                new Theme(THEME_BLUY_GRAY, "Bluy Gray"),
                new Theme(THEME_TURTLY_SEA, "Turtly Sea"),
                new Theme(THEME_PIXIE_FALLS, "Pixie Falls"),
                new Theme(THEME_RED, "Oof Hot"),
                new Theme(THEME_WANDERING_DUSK, "Wandy Dusk"),
                new Theme(THEME_DAWN, "Relaxing Dawn"),
                new Theme(THEME_DEEPPURPLE, "Quite Purply"),
                new Theme(THEME_BLUE, "Even Purplier"),
                new Theme(THEME_PURPLE, "Definitely Purple"),
                new Theme(THEME_ORANGE, "Tantalizing Torange"),
                new Theme(THEME_PINK, "Pinky Promises"),
                new Theme(THEME_BROWN, "Delicious Brownie"),
                new Theme(THEME_TEAL, "Earthy Teal"),
                new Theme(THEME_LIGHT_GREEN, "Greeny Gorilla"),
                new Theme(THEME_LIGHT_BLUE, "Lightly Skyish"),
                new Theme(THEME_CYAN, "Cyanic Teal"),
                new Theme(THEME_BLUEGRAY, "Icy Hills"),
                new Theme(THEME_WHITE_GREEN, "Greeny Everest")
        };
        return themes;
    }

    public static Theme[] getAllTextStyles(Context context) {
        Theme[] styles = {
                new Theme(TEXT_DEFAULT, context.getString(R.string.action_default)),
                new Theme(TEXT_PESSOA, "Pessoa"),
                new Theme(TEXT_LOU, "Lou"),
                new Theme(TEXT_BURGESS, "Burgess"),
                new Theme(TEXT_BOWIE, "Bowie"),
                new Theme(TEXT_BRIE, "Brie"),
                new Theme(TEXT_MATSSON, "Matsson"),
                new Theme(TEXT_ISAKOV, "Isakov"),
                new Theme(TEXT_ADAMS, "Adams"),
                new Theme(TEXT_IRWIN, "Irwin"),
                new Theme(TEXT_TARKOVSKY, "Tarkovsky"),
                new Theme(TEXT_EBERT, "Ebert"),
                new Theme(TEXT_TOLKIEN, "Tolkien"),
                new Theme(TEXT_ASIMOV, "Asimov"),
                new Theme(TEXT_KUBRICK, "Kubrick"),
        };
        return styles;
    }

    /**
     * Returns a {@link GradientDrawable} containing a linear gradient with the given style's colors
     *
     * @param context Context
     * @param style The style resource contaning the background color definition (colorMainGradient[Start|End])
     * @return {@link GradientDrawable} containing a linear gradient with the given style's colors
     */
    public static GradientDrawable fetchBackgroundGradient(Context context, @StyleRes int style) {
        TypedArray gradientColors = context.obtainStyledAttributes(style, R.styleable.BaseTwistyTheme);

        GradientDrawable gradientDrawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{gradientColors.getColor(R.styleable.BaseTwistyTheme_colorMainGradientStart, Color.BLUE),
                          gradientColors.getColor(R.styleable.BaseTwistyTheme_colorMainGradientEnd, Color.BLUE)});

        gradientColors.recycle();

        return gradientDrawable;
    }

    /**
     * Fetches and returns a Styleable value
     * @param context
     * @param styleable The styleable to fetch
     * @param style Property of the styleable to fetch
     * @param defaultAttr default attr to return if styleable can't be fetched
     * @return
     */
    public static int fetchStyleableAttr(Context context, @StyleRes int style, @StyleableRes int[] styleable, @StyleableRes int styleableStyle, @AttrRes int defaultAttr) {
        TypedArray textColors = context.obtainStyledAttributes(style, styleable);

        int color = textColors.getColor(styleableStyle, fetchAttrColor(context, defaultAttr));
        textColors.recycle();

        return color;
    }

    /**
     * Gets a color from an attr resource value
     *
     * @param context Context
     * @param attrRes The attribute resource (ex. R.attr.colorPrimary)
     * @return @ColorRes
     */
    public static int fetchAttrColor(Context context, @AttrRes int attrRes) {
        final TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attrRes, value, true);
        return value.data;
    }

    /**
     * Gets a boolean from an attr resource value
     *
     * @param context Context
     * @return @ColorRes
     */
    public static boolean fetchAttrBool(Context context, @StyleRes int style, @StyleableRes int boolRes) {
        TypedArray bool = context.obtainStyledAttributes(style, R.styleable.BaseTwistyTheme);

        boolean finalBool = bool.getBoolean(boolRes, false);
        bool.recycle();

        return finalBool;
    }

    public static Drawable fetchAttrDrawable (Context context, @AttrRes int attrRes) {
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(attrRes, outValue, true);
        return ContextCompat.getDrawable(context, outValue.resourceId);
    }

    public static int dpToPix(Context context, float dp) {
        return (int) (TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }

    /**
     * Fetches a drawable from a resource id (can be a vector drawable),
     * tints with {@param colorAttrRes} and returns it.
     * @param context {@link Context}
     * @param drawableRes resource id for the drawable
     * @param colorAttrRes attr res id for the tint
     * @return a tinted drawable
     */
    public static Drawable fetchTintedDrawable(Context context, @DrawableRes int drawableRes, @AttrRes int colorAttrRes) {
        Drawable drawable = DrawableCompat.wrap(ContextCompat.getDrawable(context, drawableRes)).mutate();
        DrawableCompat.setTint(drawable, ThemeUtils.fetchAttrColor(context, colorAttrRes));
        drawable.invalidateSelf();
        return drawable;
    }

    /**
     * Creates and returns a {@link GradientDrawable} shape with custom radius and colors.
     * @param context Current context
     * @param backgroundColors 2 or 3 int array with the shape background colors
     * @param strokeColor Color of the shape stroke
     * @param cornerRadius Radius of the shape in dp
     * @param strokeWidth Stroke width in dp
     * @return A {@link GradientDrawable} with the set arguments
     */
    public static GradientDrawable createSquareDrawable(Context context, int[] backgroundColors, int strokeColor, int cornerRadius, float strokeWidth) {
        GradientDrawable gradientDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, backgroundColors);
        gradientDrawable.setStroke(ThemeUtils.dpToPix(context, strokeWidth), strokeColor);
        gradientDrawable.setCornerRadius(ThemeUtils.dpToPix(context, cornerRadius));

        return gradientDrawable;
    }

    /**
     * Creates and returns a {@link GradientDrawable} shape with custom radius and colors.
     * @param context Current context
     * @param backgroundColor Shape background color
     * @param strokeColor Color of the shape stroke
     * @param cornerRadius Radius of the shape in dp
     * @param strokeWidth Stroke width in dp
     * @return A {@link GradientDrawable} with the set arguments
     */
    public static GradientDrawable createSquareDrawable(Context context, int backgroundColor, int strokeColor, int cornerRadius, float strokeWidth) {
        int[] colors = {backgroundColor, backgroundColor};
        return createSquareDrawable(context, colors, strokeColor, cornerRadius, strokeWidth);
    }

    /**
     * Creates and returns a {@link GradientDrawable} shape with custom radius and colors.
     * Pass 0 to either of the color arguments to make it transparent
     * @param context Current context
     * @param backgroundColor Shape background color
     * @param strokeColor Color of the shape stroke
     * @param cornerRadius Radius of the shape in dp
     * @param strokeWidth Stroke width in dp
     * @return A {@link GradientDrawable} with the set arguments
     */
    public static GradientDrawable createSquareDrawableAttr(Context context, int backgroundColor, int strokeColor, int cornerRadius, float strokeWidth) {
        int color = backgroundColor == 0 ? Color.TRANSPARENT : ThemeUtils.fetchAttrColor(context, backgroundColor);
        int[] colors = {color, color};
        return createSquareDrawable(context, colors,
                                    strokeColor == 0 ? Color.TRANSPARENT : ThemeUtils.fetchAttrColor(context, strokeColor),
                                    cornerRadius, strokeWidth);
    }

    /**
     * Tints a drawable with {@param colorAttrRes} and returns it.
     * @param context {@link Context}
     * @param drawableRes drawableRes to be tinted
     * @param colorAttrRes attr res id for the tint
     * @return a tinted drawable
     */
    public static Drawable tintDrawable(Context context, @DrawableRes int drawableRes, @AttrRes int colorAttrRes) {
        Drawable drawable = AppCompatResources.getDrawable(context, drawableRes).mutate();
        Drawable wrap = DrawableCompat.wrap(drawable).mutate();
        DrawableCompat.setTint(wrap, ThemeUtils.fetchAttrColor(context, colorAttrRes));
        DrawableCompat.setTintMode(wrap, PorterDuff.Mode.SRC_IN);

        return wrap;
    }

    /**
     * @return A ImageSpan with the given size multiplier. Supports vector drawables
     */
    public static ImageSpan getIconSpan(Context context, float size) {
        Drawable drawable = AppCompatResources.getDrawable(context, R.drawable.ic_history_off);
        drawable.setBounds(0, 0, (int) (drawable.getIntrinsicWidth() * size), (int) (drawable.getIntrinsicHeight() * size));

        return new ImageSpan(drawable);
    }

    public static int spToPx(float sp, Context context) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.getResources().getDisplayMetrics());
    }

    /**
     * afollestad's MaterialDialog library only allows corner round on versions >2.0.0
     * However, it's only available in Kotlin, and rewriting the app to use Kotlin would be a major
     * task, so this function does a workaround to get dialog corner rounding working.
     *
     * Rounds and returns the dialog.
     *
     * @param context The dialog context
     * @param dialog The dialog to be rounded
     */
    /** The colour of text on a dialog, which takes the app theme's bar colour as its background. */
    public static int dialogTextColor(Context context) {
        int bg = dialogSurface(context);
        return ColorUtils.calculateLuminance(bg) > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
    }

    /**
     * The colour of every popup: a calm surface that only hints at the app theme (a bright cyan or pink theme no
     * longer turns the whole popup cyan or pink).
     */
    public static int dialogSurface(Context context) {
        return cardSurface(context);
    }

    /**
     * The one colour of every card and popup: the theme's bar colour with a little gray in it (a light theme gets
     * a soft tinted gray, a dark theme a slightly lighter version of its bar). The website's cards and tables use
     * the same recipe, and popups are exactly the same colour as the cards.
     */
    public static int cardSurface(Context context) {
        int bar = fetchAttrColor(context, R.attr.colorActionBar) | 0xFF000000;
        boolean light = ColorUtils.calculateLuminance(bar) > 0.5;
        int mixed = light ? ColorUtils.blendARGB(bar, 0xFF8A8A8A, 0.14f) : ColorUtils.blendARGB(bar, 0xFFFFFFFF, 0.09f);
        return mixed | 0xFF000000;   // blendARGB can round the alpha down to 254, and the contrast checks need a fully opaque colour
    }

    /**
     * Makes the card of a custom popup (the white rounded card drawn in its layout) the same surface colour as every
     * other popup, and fixes any text that would be hard to read on it.
     */
    public static void styleDialogView(Context context, android.view.View root) {
        if (root == null) return;
        final int surface = dialogSurface(context);
        final int text = ColorUtils.calculateLuminance(surface) > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
        android.graphics.drawable.Drawable bg = root.getBackground();
        if (bg instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) bg.mutate();
            g.setColor(surface);
            g.setStroke(dpToPix(context, 1), ColorUtils.setAlphaComponent(text, 60));
        } else if (bg instanceof android.graphics.drawable.ColorDrawable) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(surface);
            g.setCornerRadius(dpToPix(context, 12));
            g.setStroke(dpToPix(context, 1), ColorUtils.setAlphaComponent(text, 60));
            root.setBackground(g);
        } else {
            return;   // not a card: leave it as the layout made it
        }
        try {
            fixTextContrast(root, surface, text, true);
        } catch (RuntimeException e) {
            // fixing text colours must never be able to break a popup
        }
    }

    private static void fixTextContrast(android.view.View v, int surface, int text, boolean isRoot) {
        if (!isRoot && v.getBackground() != null) return;   // it has a background of its own (a chip, a button, a card inside)
        if (v instanceof android.widget.TextView && !(v instanceof android.widget.Button)) {
            android.widget.TextView tv = (android.widget.TextView) v;
            int c = tv.getCurrentTextColor();
            if (ColorUtils.calculateContrast(c | 0xFF000000, surface) < 3.0) {
                tv.setTextColor(ColorUtils.setAlphaComponent(text, Math.max(Color.alpha(c), 140)));
            }
            int h = tv.getCurrentHintTextColor();
            if (ColorUtils.calculateContrast(h | 0xFF000000, surface) < 2.0) tv.setHintTextColor(ColorUtils.setAlphaComponent(text, 120));
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fixTextContrast(g.getChildAt(i), surface, text, false);
        }
    }

    /** Gives a dialog made by AndroidX (such as a list setting's choices) the same rounded, themed look. */
    public static void styleSupportDialog(Context context, android.app.Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        final int bg = dialogSurface(context);
        final int text = ColorUtils.calculateLuminance(bg) > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
        int accent = fetchAttrColor(context, R.attr.colorAccent) | 0xFF000000;
        if (ColorUtils.calculateContrast(accent, bg) < 2.0) accent = text;
        final int accentFinal = accent;
        GradientDrawable card = new GradientDrawable();
        card.setColor(bg);
        card.setCornerRadius(dpToPix(context, 12));
        card.setStroke(dpToPix(context, 1), ColorUtils.setAlphaComponent(text, 60));
        android.view.Window w = dialog.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(card, dpToPix(context, 8)));
        final android.view.View root = w.getDecorView();
        root.post(() -> tintSupportDialogViews(root, text, accentFinal));
    }

    private static void tintSupportDialogViews(android.view.View v, int text, int accent) {
        if (v instanceof android.widget.CheckedTextView) {
            android.widget.CheckedTextView c = (android.widget.CheckedTextView) v;
            c.setTextColor(text);
            c.setCheckMarkTintList(android.content.res.ColorStateList.valueOf(accent));
        } else if (v instanceof android.widget.Button) {
            ((android.widget.Button) v).setTextColor(accent);
        } else if (v instanceof android.widget.TextView) {
            ((android.widget.TextView) v).setTextColor(text);
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tintSupportDialogViews(g.getChildAt(i), text, accent);
        }
    }

    public static MaterialDialog roundDialog(Context context, MaterialDialog dialog) {
        // the dialog takes the colours of the current app theme instead of always being white
        int bg = dialogSurface(context);
        int text = ColorUtils.calculateLuminance(bg) > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
        int accent = fetchAttrColor(context, R.attr.colorAccent);
        if (ColorUtils.calculateContrast(accent | 0xFF000000, bg) < 2.0) {
            accent = text;
        }
        GradientDrawable card = new GradientDrawable();
        card.setColor(bg);
        card.setCornerRadius(dpToPix(context, 12));
        card.setStroke(dpToPix(context, 1), ColorUtils.setAlphaComponent(text, 60));
        dialog.getWindow().setBackgroundDrawable(card);
        try {
            dialog.getBuilder().itemsColor(text); // the rows of a list (Bluetooth devices, choices) were dark on a dark dialog
            if (dialog.getTitleView() != null) {
                dialog.getTitleView().setTextColor(text);
            }
            android.widget.EditText input = dialog.getInputEditText();
            if (input != null) {
                input.setTextColor(text);
                input.setHintTextColor(ColorUtils.setAlphaComponent(text, 140));
            }
            if (dialog.getContentView() != null) {
                dialog.getContentView().setTextColor(ColorUtils.setAlphaComponent(text, 220));
            }
            if (dialog.getActionButton(DialogAction.POSITIVE) != null) {
                dialog.getActionButton(DialogAction.POSITIVE).setTextColor(accent);
            }
            if (dialog.getActionButton(DialogAction.NEGATIVE) != null) {
                dialog.getActionButton(DialogAction.NEGATIVE).setTextColor(text);
            }
            if (dialog.getActionButton(DialogAction.NEUTRAL) != null) {
                dialog.getActionButton(DialogAction.NEUTRAL).setTextColor(ColorUtils.setAlphaComponent(text, 170));
            }
            if (dialog.getCustomView() != null) {
                tintDialogViews(dialog.getCustomView(), text);
            }
        } catch (Exception ignored) {
            // the dialog is still readable with the default colours
        }
        return dialog;
    }

    /** Colours the text inside a dialog's custom view with the given colour. */
    private static void tintDialogViews(android.view.View view, int color) {
        if (view instanceof android.widget.TextView && !(view instanceof android.widget.Button)) {
            ((android.widget.TextView) view).setTextColor(color);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintDialogViews(group.getChildAt(i), color);
            }
        }
    }

    /**
     * afollestad's MaterialDialog library only allows corner round on versions >2.0.0
     * However, it's only available in Kotlin, and rewriting the app to use Kotlin would be a major
     * task, so this function does a workaround to get dialog corner rounding working.
     *
     * Rounds and shows the dialog.
     *
     * @param context The dialog context
     * @param dialog The dialog to be rounded
     */
    public static void roundAndShowDialog(Context context, MaterialDialog dialog) {
        roundDialog(context, dialog).show();
    }
}
