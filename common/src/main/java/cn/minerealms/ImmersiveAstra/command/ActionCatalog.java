package cn.minerealms.ImmersiveAstra.command;

import java.util.List;
import java.util.Locale;
import static cn.minerealms.ImmersiveAstra.command.ActionCatalog.Input.*;

/**
 * Player shortcuts. Paths are literals, never text supplied by a server or translation.
 * Both loaders intersect this list with the command tree sent to the current player.
 */
public enum ActionCatalog {
    HOME(open("station directory"), open("colony gui"), open("expedition"), open("workflow open"),
            open("environment panel"), open("environment forecast"), open("expedition weather"),
            open("station risk status"), open("flight berths"), open("sin")),
    VESSEL(open("vessel status"), open("vessel shift"), form("vessel shift start", MINUTES), review("vessel shift stop"),
            open("vessel enter"), open("vessel exit"), open("vessel brake"), open("vessel coast"),
            open("vessel helm"), open("vessel align"), form("vessel thrust", VECTOR), form("vessel spin", VECTOR),
            form("vessel allow", PLAYER), form("vessel revoke", PLAYER),
            open("vessel first"), open("vessel second"), review("vessel assemble"), review("vessel bind"), review("vessel restore")),
    HULL(open("vessel hull"), open("vessel hull spares"), form("vessel hull spares deposit", COUNT),
            form("vessel hull spares withdraw", COUNT), review("vessel hull repair"), review("vessel hull shield"),
            review("vessel hull drone"), review("vessel hull rescue"), open("vessel hull field"),
            form("vessel hull field", WRECK), open("vessel hull salvage"), open("vessel hull commission"),
            open("vessel hull breakup"), review("vessel hull breakup cancel")),
    BELT(open("expedition"), open("expedition weather"), form("expedition invite", PLAYER), review("expedition join"),
            review("expedition belt_survey"), review("expedition depart"), open("expedition helm"),
            open("expedition scan"), open("expedition scan far"), open("expedition scan deep"),
            review("expedition return"), review("expedition rescue"), review("expedition cancel")),
    SALVAGE(open("salvage status"), review("salvage cut"), review("salvage ruin"), review("salvage fracture"),
            open("salvage tow"), open("salvage hold"), open("salvage turn"), open("salvage align"),
            open("salvage preview"), review("salvage place"), open("salvage spin"), review("salvage split"),
            review("salvage frame"), open("salvage cargo"), review("salvage strip"), review("salvage dispatch"),
            review("salvage unload")),
    SHUTTLE(form("elevator shuttle book", STOP), review("elevator shuttle cancel"), open("elevator shuttle list"),
            open("flight berths"), form("flight passenger", PLAYER), open("flight disembark"),
            form("flight board", PLAYER), form("flight uninvite", PLAYER),
            open("elevator board"), open("elevator exit"), form("elevator invite", PLAYER), form("elevator revoke", PLAYER)),
    FLIGHT(form("s50 dock", STATION), open("s50 leave"), open("s50 board"), review("s50 return"),
            open("s50 collect"), open("tanker status"), review("tanker refuel"), form("tanker launch", TANKER),
            form("tanker recover", PAD), form("satellite load", PAD), form("satellite unload", PAD),
            form("satellite service", RELAY)),
    SUPPLY(open("refund"), form("refund redirect", ORDER), review("lunar bus"), review("lunar bus clear"),
            open("station risk status"), review("station risk align"), review("station risk install"),
            review("station risk enable"), review("station risk disable"), review("station risk uninstall"),
            review("station risk deposit"), review("station risk withdraw")),
    DIPLOMACY(open("diplomacy status"), review("diplomacy dispatch"), review("diplomacy origin"),
            review("diplomacy destination"), review("diplomacy claim"), review("diplomacy settle"),
            review("diplomacy ceasefire"), review("diplomacy treaty"), review("diplomacy truce"),
            review("diplomacy cancel"));

    public enum Input { DIRECT, REVIEW, PLAYER, MINUTES, COUNT, VECTOR, STOP, WRECK, ORDER, STATION, RELAY, PAD, TANKER }
    public record Action(String path, Input input) {
        public String key() {
            return path.replace(' ', '.') + (input == WRECK ? ".wreck" : "");
        }
    }
    public final List<Action> actions;
    ActionCatalog(Action... actions) { this.actions = List.of(actions); }
    public String id() { return name().toLowerCase(Locale.ROOT); }
    private static Action form(String path, Input input) { return new Action(path, input); }
    private static Action open(String path) { return form(path, DIRECT); }
    private static Action review(String path) { return form(path, REVIEW); }
}
