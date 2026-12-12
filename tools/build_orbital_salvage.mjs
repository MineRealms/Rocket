// Draw the derelict station kit and Corona Jelly from scratch. Run with Node 22+.
import { mkdirSync, writeFileSync } from "node:fs";
import { gzipSync, deflateSync, crc32 } from "node:zlib";
const root = new URL("../forge-1.20.1-47.4.29-mdk/src/main/resources/",import.meta.url);
const id = "immersiveastra:", assets = "assets/immersiveastra/", data = "data/immersiveastra/";
function save(path, contents) {
  const target = new URL(path,root);
  mkdirSync(new URL("./",target),{recursive:true});
  writeFileSync(target,Buffer.isBuffer(contents) ? contents : JSON.stringify(contents,null,2)+"\n");
}
const byte = n => Buffer.from([n]), join=(...bytes)=>Buffer.concat(bytes);
function int(n){const b=Buffer.alloc(4);b.writeUInt32BE(n>>>0);return b;}
function utf(name){const b=Buffer.from(name);return join(Buffer.from([0,b.length]),b);}
const tag = (type,key,...contents)=>join(byte(type),utf(key),...contents);
const list=(key,...n)=>tag(9,key,byte(3),int(n.length),...n.map(int));
// Empty volume for docking tests. A single bottom marker keeps StructureTemplate nonempty.
save(data+"structures/drift_empty.nbt",gzipSync(tag(10,"",
    tag(3,"DataVersion",int(3465)),list("size",39,10,31),
    tag(9,"palette",byte(10),int(1),tag(8,"Name",utf("minecraft:stone")),byte(0)),
    tag(9,"blocks",byte(10),int(1),list("pos",0,0,0),tag(3,"state",int(0)),byte(0)),
    tag(9,"entities",byte(10),int(0)),byte(0))));
const model = name => id+"block/"+name;
for (const name of ["drift_hull","drift_walkway","drift_relay","drift_beacon","drift_array"]) {
  const relay=name==="drift_relay";
  const block=key=>({model:model(key)});
  save(assets+"blockstates/"+name+".json",{variants:relay ?
    {"lit=false":block(name),"lit=true":block(name+"_lit")} : {"":block(name)}});
  for (const key of relay?[name,name+"_lit"]:[name]) {
    save(assets+"models/block/"+key+".json",{parent:"minecraft:block/cube_all",textures:{all:model(key)}});
  }
  save(assets+"models/item/"+name+".json",{parent:model(name)});
  save(data+"loot_tables/blocks/"+name+".json",{type:"minecraft:block",pools:[{rolls:1,
      entries:[{type:"minecraft:item",name:id+name}],conditions:[{condition:"minecraft:survives_explosion"}]}]});
}
save(assets+"models/item/orbit_receiver.json",{parent:"minecraft:item/generated",textures:{layer0:id+"item/orbit_receiver"}});
save(assets+"models/item/corona_jelly_spawn_egg.json",{parent:"minecraft:item/template_spawn_egg"});
save(data+"recipes/orbit_receiver.json",{type:"minecraft:crafting_shaped",category:"equipment",
    pattern:[" T ","PGP","PCP"],key:{T:{item:"minecraft:redstone_torch"},G:{item:"minecraft:glass_pane"},
        C:{tag:"forge:circuits/mv"},P:{tag:"forge:plates/copper"}},result:{item:id+"orbit_receiver"}});
save(data+"recipes/drift_relay.json",{type:"minecraft:crafting_shaped",category:"misc",pattern:[" T ","PCP"],
    key:{T:{item:"minecraft:redstone_torch"},C:{tag:"forge:circuits/lv"},P:{tag:"forge:plates/copper"}},
    result:{item:id+"drift_relay"}});
function chunk(type,contents=Buffer.alloc(0)){
  const part=join(Buffer.from(type),contents);return join(int(contents.length),part,int(crc32(part)));
}
function png(name,w,h,at){
  const out=Buffer.alloc(h*(4*w+1));
  for(let y=0;y<h;y++)for(let x=0;x<w;x++)out.writeUInt32BE(at(x,y)>>>0,y*(4*w+1)+1+x*4);
  save(name,join(Buffer.from("89504e470d0a1a0a","hex"),chunk("IHDR",join(int(w),int(h),Buffer.from([8,6,0,0,0]))),
      chunk("IDAT",deflateSync(out)),chunk("IEND")));
}
let size=32, art=new Uint32Array(1024);
const tiles=[];
function pixel(x,y,c){if(x>=0&&y>=0&&x<size&&y<size)art[y*size+x]=(c<<8|255)>>>0;}
function rect(x,y,w,h,c){for(let i=x;i<x+w;i++)for(let j=y;j<y+h;j++)pixel(i,j,c);}
function circle(x,y,r,c){for(let i=0;i<size;i++)for(let j=0;j<size;j++)if((x-i)**2+(y-j)**2<=r*r)pixel(i,j,c);}
function tint(c,k){const p=n=>Math.min(255,Math.max(0,(n&255)+k));return p(c>>16)<<16|p(c>>8)<<8|p(c);}
function frame(x,y,w,h,c){
  rect(x,y,w,h,black);rect(x+1,y+1,w-2,h-2,tint(c,-34));rect(x+1,y+1,w-3,h-3,tint(c,45));rect(x+2,y+2,w-4,h-4,c);
}
function emit(name,noise=4){
  for(let i=0;i<art.length;i++)if(art[i])art[i]=(tint(art[i]>>>8,((Math.imul(i^11731,0x68bc21eb)>>>8)%(noise*2+1))-noise)<<8|255)>>>0;
  png(assets+"textures/"+name+".png",size,size,(x,y)=>art[y*size+x]);
  if(size===32)tiles.push(art);
  art=new Uint32Array(size*size);
}
const black=0x101622, iron=0x344057, steel=0x5d7182, white=0xb7c8c6, yellow=0xffc552, rust=0xad5229,
 sky=0x74f7ee, cyan=0x2d98bd, ash=0x879caa, frost=0xd9fffd;
function bolts(){
  for(const x of [3,27])for(const y of [3,27]){rect(x,y,2,2,black);pixel(x,y,white);}
}
frame(0,0,32,32,steel);frame(4,4,24,24,ash);frame(8,8,16,16,steel);
for(let j=0;j<4;j++)for(let i=0;i<8;i++) {
  pixel(i+13-j,j+10,ash);pixel(17-i+j,21-j,iron);
}
for(let x=10;x<=21;x+=3)rect(x,15,2,2,iron);
rect(6,7,1,6,white);rect(25,22,1,3,rust);bolts();emit("block/drift_hull",7);
frame(0,0,32,32,iron);
for (let y=3;y<30;y+=4)frame(6,y,20,4,steel);
for (const x of [2,26]){
  rect(x,0,4,32,black);
  for(let y=0;y<32;y++)for(let i=0;i<4;i++)if((i+y)%8<5)pixel(x+i,y,i===0?rust:yellow);
}
for(let i=0;i<8;i++){rect(8+i,14-i,2,3,yellow);rect(22-i,14-i,2,3,yellow);}
emit("block/drift_walkway");
frame(0,0,32,32,ash);
for(let x=2;x<30;x+=7)for(let y=2;y<30;y+=7){
  frame(x,y,7,7,0x394990);rect(x+2,y+2,3,1,0x5f91d6);
  rect(x+3,y+4,3,1,0x342c69);
}
for(let t=0;t<18;t++)pixel(29-t,2+t-(t%4),black);
bolts();emit("block/drift_array",3);
for(const lit of [false,true]){
  const l=lit?sky:yellow, s=lit?cyan:rust;
  frame(0,0,32,32,steel);frame(5,4,22,19,iron);rect(8,7,16,13,black);
  for(let i=0;i<14;i++){
    const y=14-Math.round(4*Math.sin(i*.68));rect(9+i,y-1,1,2,l);pixel(9+i,y+1,s);
  }
  for(let x=6;x<26;x+=5){rect(x,24,4,3,black);rect(x+1,25,2,1,l);}
  bolts();emit("block/drift_relay"+(lit?"_lit":""));
}
frame(0,0,32,32,iron);
for (const [d,c] of [[14,black],[13,steel],[12,black],[11,cyan],[9,sky],[8,frost],[6,sky],[5,iron],[4,cyan],[3,frost]])
  circle(15.5,15.5,d,c);
for(const x of [2,26]){rect(x,14,4,4,steel);rect(x+1,15,2,2,yellow);}
bolts();emit("block/drift_beacon");
frame(18,1,4,13,steel);rect(18,2,4,3,yellow);frame(5,6,5,14,steel);
frame(5,9,22,22,iron);frame(7,11,18,13,steel);
rect(9,13,14,9,black);circle(15,17,4,cyan);circle(15,17,3,black);rect(15,13,1,9,sky);
rect(10,17,10,1,sky);rect(17,14,2,2,yellow);
rect(8,25,7,3,yellow);rect(18,25,5,2,ash);emit("item/orbit_receiver",2);
png("../../../../.local-cache/p1/orbit/sprites.png",896,128,(x,y)=>tiles[Math.floor(x/128)][Math.floor(y/4)*32+Math.floor(x%128/4)]);

// Entity atlas uses Minecraft cuboid unwrap. Treat each face independently for seamless bright radial bands.
size=128;art=new Uint32Array(size*size);
const purple=0x422976, orchid=0xb270dc, mint=0x86ffe5;
function face(x,y,w,h,part) {
  for(let a=0;a<w;a++)for(let b=0;b<h;b++){
    const i=Math.abs(a-(w-1)/2), j=b/h;
    let c=purple;
    if(part==="crown"){
      c=[0x7745a6,0x9358bc,0x6535a1,0x513582,0x382769][Math.min(4,Math.floor(j*5))];
      if(Math.abs(i%12-(2+Math.sin(j*3.14)*3))<1)c=orchid;
      if((i<1||Math.abs(i-10)<1)&&j>.25)c=mint;
      if(i<4&&j>.35&&j<.86)c=i<2?frost:cyan;
    }else if(part==="dome"){
      c=j<.33?0xdd98f9:orchid;if(i<2||i>7)c=purple;if(i<1)c=mint;
    }else if(part==="rim"){
      c=b===0?purple:b===h-1?0x276f90:((a+1)%8<3?frost:mint);
    }else if(part==="core"||part==="bud"){
      c=(i<w/4&&j<.67)?frost:(i<w/3?mint:cyan);
    }else c=j>.8?mint:(a===0?0x412f76:orchid);
    if(h>6&&w>6&&(a*43+b*27)%101<2)c=mint;
    pixel(x+a,y+b,c);
  }
}
function box(u,v,w,h,d,name){
  u*=2;v*=2;w*=2;h*=2;d*=2;
  face(u+d,v,w,d,name);face(u+d+w,v,w,d,name);
  for(const width of [d,w,d,w]){face(u,v+d,width,h,name);u+=width;}
}
box(0,0,14,7,14,"crown");box(0,22,10,3,10,"dome");box(0,36,16,2,16,"rim");
box(40,22,6,6,6,"core");box(0,55,2,6,2,"arm");box(10,55,1,5,1,"arm");box(16,55,2,2,2,"bud");
emit("entity/corona_jelly",2);
