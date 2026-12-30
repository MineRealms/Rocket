package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.EnvironmentMetrics;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** The same definitions drive palette discovery, pin validation and the interpreter. */
public final class WorkflowNodes {
    public static final List<String> LASER_METRICS = List.of("laser_state", "laser_route", "laser_area",
            "laser_guard", "laser_eu", "laser_last", "laser_age");
    public static final List<String> METRICS = Stream.concat(Stream.concat(
            Stream.of("oxygen", "energy", "fuel", "docked", "range", "signals", "in_transit", "delivered", "trips",
                    "altitude", "ready", "yard_active", "yard_done", "yard_total", "yard_missing"),
            EnvironmentMetrics.KEYS.stream()), LASER_METRICS.stream()).toList();

    private static final Map<String, Spec> NODES = new LinkedHashMap<>();

    public record Spec(String id, String category, String capability, String assetKind, Map<String, String> inputs,
                       Map<String, String> outputs, Map<String, String> parameters, JsonObject defaults) {
        public CompoundTag view() {
            var data = new CompoundTag();
            data.putString("Type", id);
            data.putString("Title", "immersiveastra.workflow.node." + id);
            data.putString("Category", category);
            data.putString("Inputs", String.join(",", inputs.keySet()));
            data.putString("Outputs", String.join(",", outputs.keySet()));
            data.putString("InputTypes", String.join(",", inputs.values()));
            data.putString("OutputTypes", String.join(",", outputs.values()));
            var fields = new JsonObject();
            parameters.forEach(fields::addProperty);
            data.putString("Parameters", fields.toString());
            data.putString("Defaults", defaults.toString());
            return data;
        }

        public boolean event() { return category.equals("Events"); }
    }

    static {
        define("manual", "Events", "", "", "", "next:exec", "", "");
        define("timer", "Events", "", "", "", "next:exec", "ticks:number", "ticks=100");
        define("when_ready", "Events", "", "pad", "", "next:exec,flight:text", "asset:pad", "");
        define("when_phase", "Events", "", "pad", "", "next:exec,flight:text", "asset:pad,phase:text", "phase=lift_off");
        define("when_stock", "Events", "logistics", "station", "item:item", "next:exec,value:number",
                "asset:station,item:item,operator:text,value:number,tolerance:number", "operator=below,value=3200,tolerance=32");
        define("when_signal", "Events", "signals", "signal", "", "next:exec,value:number",
                "asset:signal,value:number", "value=1");

        define("number", "Values", "", "", "", "value:number", "value:number", "value=3200");
        define("item", "Values", "", "", "", "item:item", "item:item", "item=minecraft:iron_ingot");
        define("text", "Values", "", "", "", "value:text", "value:text", "");
        define("asset", "Values", "", "", "", "asset:text", "asset:asset", "");
        define("metric", "Telemetry", "", "", "asset:text", "value:number",
                "asset:asset,metric:metric", "metric=oxygen");
        define("stock", "Telemetry", "logistics", "station", "asset:text,item:item", "value:number",
                "asset:station,item:item", "item=minecraft:iron_ingot");
        define("status", "Telemetry", "", "", "asset:text", "value:text",
                "asset:asset", "");
        define("flight", "Telemetry", "", "pad", "asset:text", "value:text", "asset:pad", "");
        define("ready", "Telemetry", "", "pad", "asset:text", "result:boolean", "asset:pad", "");
        define("compare", "Logic", "", "", "a:number,b:number", "result:boolean",
                "operator:text,value:number,tolerance:number", "operator=near,value=3200,tolerance=32");
        define("equal_text", "Logic", "", "", "a:text,b:text", "result:boolean", "value:text", "");
        define("and", "Logic", "", "", "a:boolean,b:boolean", "result:boolean", "", "");
        define("or", "Logic", "", "", "a:boolean,b:boolean", "result:boolean", "", "");
        define("not", "Logic", "", "", "condition:boolean", "result:boolean", "", "");
        define("math", "Logic", "", "", "a:number,b:number", "value:number",
                "operator:text,value:number", "operator=add,value=1");
        define("branch", "Logic", "", "", "in:exec,condition:boolean", "yes:exec,no:exec,waiting:exec", "", "");
        define("delay", "Logic", "", "", "in:exec,ticks:number", "next:exec", "ticks:number", "ticks=20");
        define("wait_until", "Logic", "", "", "in:exec,condition:boolean", "next:exec,timeout:exec",
                "timeout:number,station:station", "timeout=1200");
        define("set_variable", "Logic", "", "", "in:exec,value:number", "next:exec",
                "name:text,value:number", "name=counter,value=0");
        define("variable", "Logic", "", "", "", "value:number", "name:text", "name=counter");
        define("join", "Logic", "", "", "first:exec,second:exec", "next:exec", "", "");

        define("lp2_construct", "Flight", "flight", "pad", "in:exec,asset:text", "next:exec,failed:exec,flight:text",
                "asset:pad", "");
        for (var service : List.of("lp2_supply", "lp2_repair"))
            define(service, "Flight", "flight", "pad", "in:exec,asset:text,target:text", "next:exec,failed:exec,flight:text",
                    "asset:pad,target:station", "");
        define("lp2_status", "Telemetry", "flight", "pad", "asset:text",
                "value:text,purpose:text,energy:number,fuel:number,oxygen:number", "asset:pad", "");
        define("me_bridge", "Factory", "factory", "bus", "asset:text",
                "value:text,power:number,channel:number,active:number", "asset:bus", "");
        define("assemble", "Flight", "flight", "pad", "in:exec,asset:text,target:text", "next:exec,failed:exec,flight:text",
                "asset:pad,target:station", "");
        define("fuel", "Flight", "flight", "pad", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:pad", "");
        define("launch", "Flight", "flight", "pad", "in:exec,asset:text,target:text", "next:exec,failed:exec,flight:text",
                "asset:pad,target:location", "");
        define("hold", "Flight", "flight", "pad", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:pad", "");
        define("recover", "Flight", "flight", "pad", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:pad", "");
        define("wait_phase", "Flight", "", "pad", "in:exec,asset:text,flight:text", "next:exec,failed:exec",
                "asset:pad,phase:text,timeout:number", "phase=lift_off,timeout=3600");
        define("route", "Freight", "logistics", "route", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:route,enabled:boolean", "enabled=true");
        define("route_target", "Freight", "logistics", "route", "in:exec,asset:text,value:number", "next:exec,failed:exec",
                "asset:route,value:number", "value=3200");
        define("route_carrier", "Freight", "logistics", "route", "in:exec,asset:text,pad:text", "next:exec,failed:exec",
                "asset:route,pad:pad,enabled:boolean", "enabled=true");
        define("shuttle_clear", "Freight", "logistics", "route", "asset:text",
                "value:boolean", "asset:route", "");
        define("shuttle_wait", "Freight", "logistics", "route", "in:exec,asset:text",
                "next:exec,failed:exec", "asset:route,timeout:number", "timeout=2400");
        define("freight_request", "Freight", "logistics", "route", "in:exec,asset:text,value:number",
                "next:exec,failed:exec,request:text", "asset:route,value:number,timeout:number", "value=4,timeout=24000");
        define("bus_stock", "Freight", "logistics", "bus", "asset:text,item:item", "value:number",
                "asset:bus,item:item", "item=minecraft:iron_ingot");
        define("cargo_handoff", "Freight", "logistics", "asset", "in:exec,asset:text,destination:text,item:item,value:number",
                "next:exec,waiting:exec,failed:exec,moved:number",
                "asset:asset,destination:asset,item:item,value:number,timeout:number", "item=minecraft:iron_ingot,value=4,timeout=1200");
        define("machine_stock", "Factory", "factory", "machine", "asset:text,item:item", "value:number",
                "asset:machine,item:item", "item=minecraft:iron_ingot");
        define("machine_status", "Factory", "factory", "machine", "asset:text", "value:text",
                "asset:machine", "");
        define("machine_progress", "Factory", "factory", "machine", "asset:text", "value:number,max:number",
                "asset:machine", "");
        define("machine_control", "Factory", "factory", "machine", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:machine,enabled:boolean", "enabled=true");
        define("ae2_craft", "Factory", "factory", "bus", "in:exec,asset:text,item:item,value:number",
                "next:exec,failed:exec,request:text", "asset:bus,item:item,value:number,timeout:number", "value=1,timeout=36000");
        define("ae2_craft_wait", "Factory", "factory", "bus", "in:exec,request:text",
                "next:exec,failed:exec,value:number,status:text", "timeout:number", "timeout=36000");
        define("ae2_craft_status", "Factory", "factory", "bus", "request:text", "value:text",
                "request:text", "");
        define("freight_wait", "Freight", "logistics", "route", "in:exec,request:text",
                "next:exec,failed:exec,value:number,ship:text", "milestone:milestone,timeout:number", "milestone=complete,timeout=36000");
        define("wait_delivery", "Freight", "logistics", "route", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:route,timeout:number", "timeout=7200");
        define("elevator_progress", "Elevator", "", "elevator", "asset:text", "value:number",
                "asset:elevator", "");
        define("elevator_dispatch", "Elevator", "logistics", "elevator", "in:exec,asset:text", "next:exec,failed:exec",
                "asset:elevator,route:route", "");
        define("pipe_threshold", "Events", "signals", "pipe", "", "next:exec,value:number",
                "asset:pipe,metric:pipe_metric,item:item,operator:text,value:number,tolerance:number",
                "metric=connected,operator=at_least,value=1,tolerance=0");
        define("pipe_metric", "Signals", "signals", "pipe", "asset:text,item:item", "value:number",
                "asset:pipe,metric:pipe_metric,item:item", "metric=connected");
        define("pipe_gate", "Signals", "signals", "gate", "in:exec,asset:text",
                "next:exec,failed:exec", "asset:gate,enabled:bool", "enabled=true");
        define("pipe_switch", "Signals", "signals", "gate", "in:exec,asset:text,destination:text",
                "next:exec,failed:exec", "asset:gate,destination:gate,enabled:bool", "enabled=false");
        define("read_signal", "Signals", "signals", "signal", "asset:text", "value:number", "asset:signal", "");
        define("emit_signal", "Signals", "signals", "signal", "in:exec,asset:text,value:number", "next:exec,failed:exec",
                "asset:signal,value:number,ticks:number", "value=15,ticks=40");
        define("notice", "Logic", "", "", "in:exec,message:text", "next:exec", "message:text", "");
    }

    private WorkflowNodes() {}
    public static Spec find(String type) { return NODES.get(type); }
    public static java.util.Collection<Spec> all() { return Collections.unmodifiableCollection(NODES.values()); }

    private static void define(String id, String category, String capability, String kind, String inputs, String outputs,
                               String params, String defaults) {
        var properties = new JsonObject();
        if (!defaults.isEmpty()) {
            for (String pair : defaults.split(",")) {
                String[] parts = pair.split("=", 2);
                String value = parts[1];
                if (value.matches("-?[0-9]+")) properties.addProperty(parts[0], Long.parseLong(value));
                else if (value.equals("true") || value.equals("false")) properties.addProperty(parts[0], Boolean.parseBoolean(value));
                else properties.addProperty(parts[0], value);
            }
        }
        NODES.put(id, new Spec(id, category, capability, kind, fields(inputs), fields(outputs), fields(params), properties));
    }

    private static Map<String, String> fields(String text) {
        var entries = new LinkedHashMap<String, String>();
        if (!text.isEmpty()) {
            for (var pair : text.split(",")) {
                var parts = pair.split(":", 2);
                entries.put(parts[0], parts[1]);
            }
        }
        return Collections.unmodifiableMap(entries);
    }
}
