package app.morphe.extension.yahoofantasy.settings;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.BooleanSetting;

public class Settings extends BaseSettings {
    // Ads
    public static final BooleanSetting HIDE_ADS = new BooleanSetting("morphe_yahoofantasy_hide_ads", TRUE);

    // Sports
    public static final BooleanSetting HIDE_NFL = new BooleanSetting("morphe_yahoofantasy_hide_nfl", FALSE);
    public static final BooleanSetting HIDE_NCAAF = new BooleanSetting("morphe_yahoofantasy_hide_ncaaf", FALSE);
    public static final BooleanSetting HIDE_MLB = new BooleanSetting("morphe_yahoofantasy_hide_mlb", FALSE);
    public static final BooleanSetting HIDE_NBA = new BooleanSetting("morphe_yahoofantasy_hide_nba", FALSE);
    public static final BooleanSetting HIDE_NHL = new BooleanSetting("morphe_yahoofantasy_hide_nhl", FALSE);

    // Home
    public static final BooleanSetting HIDE_PROMO_BANNERS = new BooleanSetting("morphe_yahoofantasy_hide_promo_banners", FALSE);
}
