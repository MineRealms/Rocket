// Draw original 32 px Mercury sprites from pixel primitives. No image inputs or external packages.
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { deflateSync } from "node:zlib";
const atlas = new URL("../forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/", import.meta.url);
const preview = new URL("../.local-cache/p0/mercury/", import.meta.url);
function uint(n) { const b=Buffer.alloc(4); b.writeUInt32BE(n>>>0); return b; }
function chunk(kind,data=Buffer.alloc(0)){
    const b=Buffer.concat([Buffer.from(kind),data]); let c=-1;
    for (const x of b) { c^=x; for(let t=0;t<8;t++) c=(c>>>1)^((c&1)?0xedb88320:0); }
    return Buffer.concat([uint(data.length),b,uint(~c)]);
}
function png(path,w,h,pixel){
    const data=Buffer.alloc((4*w+1)*h);
    for(let y=0;y<h;y++) for(let x=0;x<w;x++) data.writeUInt32BE(pixel(x,y),y*(4*w+1)+1+x*4);
    writeFileSync(path,Buffer.concat([Buffer.from("89504e470d0a1a0a","hex"),chunk("IHDR",Buffer.concat(
        [uint(w),uint(h),Buffer.from([8,6,0,0,0])])),chunk("IDAT",deflateSync(data)),chunk("IEND")]));
}

const coal=0x161626,deep=0x282532,iron=0x413d50,steel=0x646072,silver=0x908693,edge=0xd5bb9c,
    husk=0x67352c,copper=0xa75330,sun=0xfa8936,gold=0xffce69,white=0xfff1b0,
    teal=0x22565b,cyan=0x4fc5bf,ice=0xc1fff2,lilac=0x8271c8;
const faces=new Map();
let buf=new Uint32Array(1024), tiles=[], seed=30095;
function rand(n){seed=(Math.imul(seed,1664525)+1013904223)>>>0; return (seed>>>12)%n;}
function tone(c,a){const v=n=>Math.min(255,Math.max(0,(n&255)+a)); return v(c>>16)<<16|v(c>>8)<<8|v(c);}
function px(x,y,c){if(x>=0&&y>=0&&x<32&&y<32)buf[y*32+x]=((c<<8)|255)>>>0;}
function box(x,y,w,h,c){for(let a=x;a<x+w;a++)for(let b=y;b<y+h;b++)px(a,b,c);}
function disc(x,y,r,c){for(let a=0;a<32;a++)for(let b=0;b<32;b++)if((a-x)**2+(b-y)**2<=r*r)px(a,b,c);}
function ring(...stops){for(let i=0;i<stops.length;i+=2)disc(15.5,15.5,stops[i],stops[i+1]);}
function panel(x,y,w,h,c){
    box(x,y,w,h,coal); box(x+1,y+1,w-2,h-2,tone(c,-20));box(x+1,y+1,w-3,h-3,tone(c,28));
    box(x+2,y+2,w-4,h-4,c);
}
function save(name,folder="block",rough=5){
    for(let i=0;i<1024;i++)if(buf[i])buf[i]=((tone(buf[i]>>>8,rand(rough*2+1)-rough)<<8)|255)>>>0;
    mkdirSync(new URL(folder+"/",atlas),{recursive:true});
    png(new URL(folder+"/mercury_"+name+".png",atlas),32,32,(x,y)=>buf[y*32+x]);
    faces.set('immersiveastra:mercury_'+name,buf);tiles.push(buf);buf=new Uint32Array(1024);
}
function shell(){
    panel(0,0,32,32,steel);panel(3,3,26,26,iron);
    for(const i of [2,27])for(const j of [2,27]){
        box(i,j,3,3,deep);box(i,j,2,2,silver);px(i,j,edge);
    }
    for(const i of [6,19]){box(1,i,2,7,copper);box(29,i,2,7,copper);}
}
function bars(x,y,n,vert,colors){
    for(let i=0;i<n;i++) {
        if(vert)box(x+i,y,1,32-2*y,colors[i%colors.length]);
        else box(x,y+i,32-2*x,1,colors[i%colors.length]);
    }
}

box(0,0,32,32,iron);
for(let i=0;i<68;i++){
    const x=rand(32),y=rand(32),c=tone(iron,rand(20)-10);
    for(let u=0;u<6;u++)for(let v=0;v<4;v++)
        if((u-3)**2+(v-2)**2<9)px((x+u)&31,(y+v)&31,c);
}
for(let i=0;i<28;i++)box(rand(32),rand(32),rand(3)+1,1,rand(5)?deep:0x79564a);
save("sintered_basalt","block",9);
for(let j=0;j<4;j++)for(let i=-1;i<3;i++)panel(16*i+8*(j%2),j*8,16,8,tone(iron,rand(18)-9));
save("pitch_bricks","block",7);
shell();panel(6,6,20,20,steel);box(8,8,16,1,silver);
for(const y of [10,18]){box(9,y,2,4,iron);box(21,y,2,4,iron);}
box(13,13,6,6,iron);box(14,14,4,4,copper);box(15,15,2,2,edge);save("cermet_plate");
shell();bars(5,5,22,false,[coal,deep,silver,steel]);box(15,4,2,24,iron);save("radiator");
panel(0,0,32,32,iron);bars(0,6,20,false,[coal,husk,copper,sun,gold,copper,husk,deep,iron,steel]);
for(const x of [2,26]){panel(x,2,5,28,steel);box(x+2,9,1,14,edge);}save("heat_bus");
shell();ring(12,coal,11,teal,10,cyan,9,ice,7,white,6,ice);
for(let i=0;i<4;i++){box(13,i*7+3,6,2,iron);box(i*7+3,13,2,6,iron);}
ring(5,teal,4,cyan,3,ice);save("arc_lamp");
shell();ring(12,coal,11,copper,10,gold,9,husk,8,deep);
for(let i=0;i<12;i++){
    const a=i*Math.PI/6;
    box(15+Math.round(9*Math.cos(a)),15+Math.round(9*Math.sin(a)),2,2,i%3?sun:white);
}
ring(6,copper,5,sun,4,gold,3,white,2,sun);save("sun_dial");
panel(0,0,32,32,teal);for(let x=2;x<30;x++)for(let y=2;y<30;y++){
    const d=Math.abs(x-15.5)+Math.abs(y-15.5);
    px(x,y,[ice,cyan,teal,lilac,iron,deep,teal,cyan][Math.floor(d/2)%8]);
}
ring(5,coal,4,copper,3,gold,1,white);save("iridescent_tile");
for(const open of [false,true]){
    const t=open?"_on":"", lamp=open?ice:gold,light=open?cyan:sun,dim=open?teal:husk;
    shell();panel(5,4,22,24,deep);
    for(let y=7;y<27;y+=4){box(7,y,18,3,dim);box(8,y,16,1,light);box(10,y,12,1,lamp);}
    box(14,4,4,24,steel);box(15,4,1,24,silver);save("cooling_fin"+t);
    shell();bars(5,5,22,true,[iron,coal,dim,light]);box(5,14,22,4,steel);box(7,15,18,2,lamp);save("cooling_fin"+t+"_top");
    shell();panel(5,5,22,13,deep);
    for(let x=8;x<24;x+=3){const h=4+rand(5);box(x,16-h,2,h,light);box(x,16-h,2,1,lamp);}
    panel(6,19,20,8,iron);box(8,21,9,3,coal);box(19,21,5,3,light);box(20,21,3,1,lamp);save("ore_sorter"+t);
    shell();ring(12,coal,11,dim,10,light,9,deep);
    for(let y=6;y<14;y++){box(15-(y-6),y,2+2*(y-6),1,lamp);}
    box(13,13,6,11,light);box(15,14,2,11,lamp);save("ore_sorter"+t+"_top");
}
ring(14,coal,13,husk,12,copper,11,edge,10,white,8,copper,7,coal);
for(let x=0;x<32;x++)for(let y=0;y<32;y++)if((x-15.5)**2+(y-15.5)**2<=36)buf[32*y+x]=0;
for (const x of [3,25]) {box(x,13,4,6,deep);box(x+1,14,2,3,cyan);}
save("ceramic_ferrule","item");
for(const [x,y,r] of [[8,16,6],[22,13,7],[15,21,8],[6,26,3],[25,25,4]]){
    for(let i=-r;i<=r;i++){const n=r-Math.abs(i);box(x-n,y+i,2*n+1,1,deep);
        if(n>0){box(x-n+1,y+i,n,1,i<0?ice:cyan);box(x+1,y+i,n-1,1,i<0?lilac:teal);}
    }
}
save("prism_grit","item");

// Shared UV bands: body at 0..15, face at 16..27, feet along the outer strip.
for(const [name,base,trim,glow,w,d] of [
    ["solar_clerk",steel,copper,cyan,8,6],["drill_walker",iron,copper,sun,8,6],
    ["drill_walker_serviced",iron,copper,cyan,8,6],["scree_beetle",iron,husk,edge,6,4],
    ["rift_spider",deep,0x6e4543,sun,6,4]
]){
    box(0,0,32,32,base);
    for(const y of [0,8,16,24])for(const x of [0,8,16,24])panel(x,y,8,8,base);
    box(0,10,32,2,trim);box(0,10,32,1,tone(trim,45));
    for(const x of [3,11,19,27]){box(x,9,2,4,deep);box(x,10,2,2,glow);}
    if(w===6) {
        for(let x=0;x<32;x+=4){box(x,1,2,5,trim);box(x,2,2,1,tone(trim,40));}
        box(8,8,8,6,base);box(11,8,2,6,trim);
    }
    const y=16+d;
    box(d,y,w,d,coal);box(d+1,y+1,w-2,d-2,base);
    if(w===8){
        box(d,y,w,1,trim);box(d,y+1,w,3,coal);
        box(d+1,y+2,6,1,glow);box(d+3,y+1,2,3,glow);box(d+3,y+2,2,1,white);
    }else{
        for(const x of [d,d+4])box(x,y+1,2,2,glow);
        if(name==="rift_spider"){box(d+2,y,2,1,sun);box(d+2,y+2,2,1,sun);}
    }
    bars(5,29,3,false,[iron,trim,deep]);save(name,"entity");
}
mkdirSync(preview,{recursive:true});
png(new URL("sprites.png",preview),5*136,5*136,(x,y)=>{
    const tile=tiles[Math.floor(y/136)*5+Math.floor(x/136)];
    x=x%136-4;y=y%136-4;
    return (tile && x>=0 && y>=0 && x<128 && y<128 && tile[(y>>2)*32+(x>>2)]) || 0x141722ff;
});

// Optional inspection render of the two NBT block layouts. Entities are omitted.
function layout(name,width,height,base){
    const path=new URL("mercury_"+name+".json",preview);
    if(!existsSync(path))return;
    const grid=JSON.parse(readFileSync(path,"utf8"));
    const pixels=new Uint32Array(width*height);
    const placed=new Set(grid.map(([x,y,z])=>x+","+y+","+z));
    for(let y=0;y<height;y++)for(let x=0;x<width;x++){
        const c=tone(0x191928,Math.floor(y/height*13)-8);
        pixels[x+y*width]=((c<<8)|255)>>>0;
    }
    const maxX=Math.max(...grid.map(p=>p[0])),maxZ=Math.max(...grid.map(p=>p[2]));
    const span=16;
    for(const [x,y,z,b] of grid.sort(([x,y,z],[a,c,d])=>x+y+z-a-c-d)){
        const cx=width/2+(x-z-(maxX-maxZ)*.5)*span,cy=base+(x+z)*span/2-y*span;
        for(const [dx,dy,dz] of [[0,0,1],[1,0,0],[0,1,0]]){
            if(placed.has((x+dx)+","+(y+dy)+","+(z+dz)))continue;
            const tile=faces.get(dy&&faces.has(b+"_top")?b+"_top":b);
            for(let i=0;i<span;i++)for(let j=0;j<span;j++){
                for(let k=0;k<2;k++){
                    let u=i*2+k,v=j*2;
                    if(dx)u=31-u;
                    const rgba=tile?tile[u+v*32]:((u<2||v<2||u>29||v>29||v%18===4)?0x42292bff:u%6<2?0x704132ff:0xb5734bff);
                    const color=tone(rgba>>>8,dy?16:dx?-8:-22);
                    let sx,sy;
                    if(dy){
                        sx=cx+i-j+k-1;sy=cy+Math.floor((i+j)/2);
                    } else{
                        if(k)continue;
                        sx=dx?cx+i:cx-1-i;
                        sy=cy+span-Math.floor((i+1)/2)+j;
                    }
                    if(sx>=0&&sy>=0&&sx<width&&sy<height)pixels[sx+sy*width]=((color<<8)|255)>>>0;
                }
            }
        }
    }
    png(new URL(name+".png",preview),width,height,(x,y)=>pixels[x+width*y]);
}
layout("solar_dispatch",620,450,153);
layout("sorting_yard",810,530,129);
