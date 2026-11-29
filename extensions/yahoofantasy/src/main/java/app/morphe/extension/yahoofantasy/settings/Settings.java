package app.morphe.extension.yahoofantasy.settings;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.StringSetting;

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
    public static final BooleanSetting HIDE_SHOP_BUTTON = new BooleanSetting("morphe_yahoofantasy_hide_shop_button", FALSE);

    // League
    public static final BooleanSetting DISABLE_LEAGUE_TAB_SWIPE = new BooleanSetting("morphe_yahoofantasy_disable_league_tab_swipe", TRUE);

    // Players
    public static final BooleanSetting CLASSIC_PLAYERS_LIST = new BooleanSetting("morphe_yahoofantasy_classic_players_list", TRUE);
    public static final BooleanSetting REMEMBER_PLAYERS_FILTERS = new BooleanSetting("morphe_yahoofantasy_remember_players_filters", TRUE);
    /** The last filters of the Players tab, by sport, as JSON. */
    public static final StringSetting PLAYERS_FILTERS = new StringSetting("morphe_yahoofantasy_players_filters", "{}");
}
