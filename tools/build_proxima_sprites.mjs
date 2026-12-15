// Deterministic 32 px game sprites and 128 x 64 articulated entity skins.
// Run from the repository root with Node 24.
import {mkdirSync, writeFileSync} from 'node:fs';
import {deflateSync, crc32} from 'node:zlib';
const base = 'forge/src/main/resources/assets/immersiveastra/textures/';
const pack = [];
let width, height, pixels, seed = 373921;
const rand = n => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296 * n | 0;
const color = s => !s ? 0 : typeof s === 'number' ? s : parseInt(s+'ff',16);
const make = (w=32,h=32,fill=0) => {
    width=w; height=h; pixels=new Uint32Array(w*h).fill(color(fill));
};
const dot = (x,y,c) => {
    x=Math.round(x); y=Math.round(y);
    if(x>=0 && y>=0 && x<width && y<height) pixels[y*width+x]=color(c);
};
const box = (x,y,w,h,c) => {
    for(let j=0;j<h;j++) for(let i=0;i<w;i++) dot(x+i,y+j,c);
};
const oval = (x,y,w,h,c) => {
    for(let j=-h;j<=h;j++) for(let i=-w;i<=w;i++) if(i*i*h*h+j*j*w*w<=w*w*h*h) dot(x+i,y+j,c);
};
const stroke = (x1,y1,x2,y2,c,size=1) => {
    let d=Math.max(Math.abs(x1-x2),Math.abs(y1-y2),1);
    for(let i=0;i<=d;i++) box(x1+(x2-x1)*i/d,y1+(y2-y1)*i/d,size,size,c);
};
const grid = fn => {
    for (let y=0;y<height;y++) for(let x=0;x<width;x++) dot(x,y,fn(x,y));
};
const u32 = n=>{const b=Buffer.alloc(4); b.writeUInt32BE(n); return b;};
function chunk(name,data) {
    const body=Buffer.concat([Buffer.from(name),data]);
    return Buffer.concat([u32(data.length),body,u32(crc32(body))]);
}
function png(path) {
    const stride=width*4+1;
    const raw=Buffer.alloc(height*stride);
    pixels.forEach((v,i)=>raw.writeUInt32BE(v,i*4+1+Math.floor(i/width)));
    const ihdr=Buffer.concat([u32(width),u32(height),Buffer.from([8,6,0,0,0])]);
    writeFileSync(path,Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
        chunk('IHDR',ihdr),chunk('IDAT',deflateSync(raw)),chunk('IEND',Buffer.alloc(0))]));
}
function save(name,type='block') {
    mkdirSync(base+type,{recursive:true});
    png(base+type+'/proxima_'+name+'.png');
    if(type!=='entity') pack.push(pixels);
}
const ink='19182b', coral='fb7b64', butter='ffe79c', mint='71fbd7';
const bark=['241a30','362437','473044','57364a','6d4753','865552','96615b'];
const red=['2e1b35','54233d','75334b','97415b','c15460','de6364','ff9372'];
const blue=['161b36','243052','345378','3e8196','50baba','76f9db','d9ffeb'];
const gold=['47283a','784338','b5693f','de9151','fdb961','ffe396','fff6c7'];
const pick=(pal,n)=>pal[Math.min(6,Math.max(0,Math.round(n)))];
make();
grid((x,y)=>pick(bark, 3+1.8*Math.sin(x*1.82+Math.sin(y*Math.PI/16))+.9*Math.cos(x*2.7+y*Math.PI/8)+rand(3)-1));
for(const [x,y] of [[7,8],[23,20]]) {
    for (let j=0;j<3;j++) oval(x,y,4-j,8-2*j,bark[1+j*2]);
    stroke(x,y-3,x,y+3,bark[1]);
}
save('veilwood');
make();
grid((x,y)=>{
    const r=Math.hypot(x-15,y-16)+.5*Math.sin(y*.5)+.6*Math.sin(x*.4);
    return Math.min(x,y,31-x,31-y)<2 ? bark[1+rand(3)] :
        pick(gold, r%3.4<1 ? 1 : 2.5+rand(2));
});
save('veilwood_top');
make();
grid((x,y)=>{
    const joint=(x+Math.floor(y/8)*11)%32;
    if(y%8===7 || joint===0)return bark[1];
    if(y%8===0 || joint===1)return bark[6];
    return pick(bark,4.4+.7*Math.sin(.47*x+y*1.8)+rand(2)-.6);
});
save('veilwood_planks');
make();
grid((x,y)=>{
    const a=(x+y)%8, b=(x+32-y)%8;
    const v=(Math.floor((x+y)/8)+Math.floor((x+32-y)/8))%2 ? a : b;
    if(a>3 && b>3)return ink;
    return [bark[2],gold[3],gold[2],bark[2]][v>3?Math.min(a,b):v];
});
save('reed_lattice');
make();
grid((x,y)=>{
    let d=Math.min(x,y,31-x,31-y);
    let r=Math.abs(x-15.5)+Math.abs(y-15.5);
    if(d<3) return [ink,'8a5772','4a3553'][d];
    if(r===9 || r===13)return '90697a';
    if(r===10 || r===12)return '2c243e';
    if(r<3)return ['c58d69','edc384','815777'][r-1];
    return ['503b55','534158','58445f'][rand(3)];
});
save('gloam_tile');
make();
grid((x,y)=>{
    let d=Math.min(x,y,31-x,31-y);
    let r=Math.abs(x-15.5)+Math.abs(y-15.5);
    if(d<4)return [ink,gold[2],bark[3],ink][d];
    if(r===9 || r===11 || r===17)return bark[3];
    if(r===10 || r===18)return gold[2];
    return pick(gold,7.2-r*.19+rand(2)*.6);
});
save('pollen_lantern');
make();
for(let j=-1;j<=7;j++) for(let i=-1;i<=6;i++) {
    const x=i*6+((j+2)%2)*3, y=j*5;
    const tone=rand(3);
    for(let k=0;k<7;k++) {
        let d=Math.min(3,k+1,6-k);
        for(let h=-d;h<=d;h++)dot(x+h,y+k,pick(red,tone+3-k*.4+(h<0?1:0)));
    }
    stroke(x-1,y,x,y+4,red[tone+4]);
}
for(let i=0;i<48;i++)dot(rand(32),rand(31),0);
save('veil_fronds');
function leaf(x,y,dx,dy,pal) {
    let length=Math.max(Math.abs(dx),Math.abs(dy));
    for(let i=0;i<length;i++) {
        let x0=x+dx*i/length, y0=y+dy*i/length;
        const r=Math.min(Math.floor(length/3),i+1,length-i);
        for(let j=-r;j<=r;j++)dot(x0-j*dy/length,y0+j*dx/length,pal[j===0?5:j<0?3:2]);
    }
}
function berry(x,y,r) {
    oval(x,y,r,r,ink);
    oval(x,y-1,r-1,r-1,red[3]);
    oval(x-1,y-1,r-2,r-2,red[5]);
    if(r>=6) {
        oval(x+1,y,r-4,r-4,red[4]);
        stroke(x+1,y+r-3,x+r-3,y+1,red[2]);
        stroke(x-r+4,y-3,x-2,y-r+3,red[6]);
    }
    box(x-2,y-2,2,2,butter);
}
function mushroom(x,y,r) {
    stroke(x,y,x+1,y-r,blue[1],Math.max(2,r/2));
    stroke(x,y,x+1,y-r,blue[4],Math.max(1,r/4));
    oval(x+1,y-r,r,Math.ceil(r*.57),blue[2]);
    oval(x+1,y-r-1,r-1,Math.ceil(r*.49),blue[4]);
    if (r>=7) {
        for(let i=-r+3;i<=r-3;i+=2) {
            const h=Math.floor(.4*Math.sqrt(r*r-i*i));
            stroke(x+i,y-r+1,x+Math.round(i*.65),y-r+h,blue[3]);
        }
        for(let i=0;i<10;i++)dot(x+rand(r)-r/2,y-r-2-rand(Math.max(1,Math.floor(r*.2))),blue[5]);
        stroke(x-r+3,y-r-2,x-r+6,y-r-4,blue[6]);
    }
    stroke(x-r+2,y-r,x+r,y-r,mint);
    box(x-1,y-r-Math.ceil(r*.35),2,1,blue[6]);
}
for(let s=0;s<3;s++) {
    make();
    for(const [dx,dy] of [[-10,-7],[11,-5],[-5,-14],[6,-11]]) {
        const x=15+dx,y=32+dy-s*4;
        stroke(15,31,x,y,bark[3],2);
        stroke(15,31,x,y,gold[2]);
        leaf(x,y,dx<0?5:-5,-6,red);
        leaf(x,y,dx<0?-4:4,-3,red);
        if(s===2)berry(x,y+2,4);
        if(s===1)oval(x,y,2,2,butter);
    }
    leaf(16,31,10,-4,red);
    leaf(16,31,-12,-4,red);
    save('dusk_briar_'+s);
    make();
    mushroom(15,30,5+s*5);
    mushroom(7,31,3+s*2);
    mushroom(24,31,3+s);
    save('frost_colony_'+s);
}
make();
leaf(16,14,10,-10,blue);
leaf(16,14,-7,-10,blue);
berry(11,15,8);berry(21,15,7);berry(16,22,8);
save('dusk_berry','item');
make();
mushroom(13,28,14);
mushroom(22,29,7);
save('frost_cap','item');
make();
for(const x of [10,20]) {
    stroke(15,15,x,27,bark[1],3);
    stroke(15,15,x,27,gold[4]);
    for(let r=7;r>2;r--) {
        oval(x,11,r,r,gold[(7-r)%3+2]);
    }
    oval(x,11,3,3,0);
}
oval(15,16,5,5,red[2]);oval(15,15,3,3,coral);box(13,13,2,2,butter);
save('seed_knot','item');
make();
oval(16,19,14,9,ink);
oval(16,18,13,8,gold[1]);
oval(16,15,13,8,gold[2]);
oval(16,14,12,7,gold[4]);
for(let n=0;n<3;n++) stroke(12+n*5,10,8+n*5,16,gold[2],2);
for(let i=0;i<24;i++) dot(8+rand(16),10+rand(8),i%2===0?mint:butter);
save('night_loaf','item');

for(const [name,cloth,trim] of [['grove_tender',red,gold],['night_guide',blue,gold]]) {
    make(128,64);
    grid((x,y)=>pick(cloth,1.75+rand(3)*.55+(x%4===0?.35:0)));
    // Eye mask beneath an embroidered brim.
    box(8,8,8,8,ink);
    box(8,9,8,1,trim[3]);
    box(9,11,2,2,mint); box(13,11,2,2,mint);
    dot(10,12,blue[3]);dot(14,12,blue[3]);
    box(11,14,2,1,trim[4]);
    box(34,10,44,1,trim[4]);
    box(34,11,44,1,trim[1]);
    box(78,2,10,3,trim[3]);
    for(const [x,y,n] of [[32,28,40],[0,55,36],[0,35,28],[48,50,12],[66,49,12]]){
        box(x,y,n,1,trim[2]);
        for(let i=0;i<n;i+=2)box(x+i,y+1,2,1,i%4===0 ? butter:cloth[5]);
        box(x,y+2,n,1,ink);
    }
    box(74,20,13,7,bark[3]);
    box(74,22,13,1,trim[4]);
    box(9,30,2,3,butter);
    box(48,53,12,2,blue[2]);
    save(name,'entity');
}
for(const deer of [false,true]){
    const p = deer ? blue:gold;
    make(128,64);
    grid((x,y)=>pick(p,2+rand(3)*.35+(y%7===0?.55:0)));
    for(let x=0;x<42;x++) {
        box(x,30+Math.round(Math.sin(x*.7)),1,2,p[4]);
        dot(x,31+Math.round(Math.sin(x*.7)),x%3? p[5]:butter);
    }
    box(6,6,6,5,p[1]);
    box(6,7,2,2,deer?mint:butter);
    box(10,7,2,2,deer?mint:butter);
    box(8,9,2,1,p[4]);
    box(31,3,4,1,ink);
    box(44,deer?51:46,10,2,ink);
    if (deer) {
        for (let x=42;x<60;x++)box(x,0,1,8,blue[4+rand(3)]);
        box(48,9,20,1,butter);
    } else {
        for (let x=44;x<88;x++) {
            box(x,0,1,8,red[3+rand(3)]);
            box(x,16,1,13,red[3+rand(3)]);
        }
        box(64,1,22,2,butter);
        for(let x=0;x<32;x+=4)box(x,52,2,2,red[4]);
    }
    save(deer?'veil_deer':'suncrest','entity');
}
for (const [name, armor, accent, fungal] of [
    ['ant_grower', ['391e24','662b22','843c2a','ae5c36'], '7ab14d', false],
    ['ant_scout', ['302023','594032','8f6946','bc8b56'], '8bfaee', false],
    ['ant_watch', ['25181e','481b23','762832','a44439'], 'ffb78b', false],
    ['ant_queen', ['21182b','3c2547','683755','964d64'], 'ffd169', false],
    ['fungal_guard', ['241730','4b2352','754473','bb69a3'], 'aefdb3', true],
    ['fungal_king', ['35142d','642441','9c3451','d05365'], 'ffe0ac', true],
    ['mushroom_follower', ['30242b','624638','9f7454','cba575'], 'e3ef87', true],
]) {
    make(128,64);
    grid((x,y)=>armor[Math.max(0, Math.min(3, (y%7===0 ? 0 : 1)+rand(3)))]);
    box(8,8,8,8,armor[1]);
    box(8,10,8,3,ink);
    box(9,11,2,1,accent);
    box(13,11,2,1,accent);
    if (fungal) {
        box(34,0,54,14,armor[2]);
        for (let i=0;i<18;i++) oval(36+rand(48),2+rand(11),1+rand(2),1, i%2 ? armor[3] : accent);
        box(34,14,54,2,armor[0]);
        for (let x=37;x<78;x+=4) stroke(x,14,x+2,20,armor[3]);
        box(78,0,36,10,armor[2]);
        for(let x=81;x<113;x+=5) oval(x,2+rand(6),1,1,accent);
    } else {
        for (const x of [88,36,56,75]) {
            box(x,27,12,1,armor[0]);
            box(x,28,12,2,armor[3]);
        }
        box(78,2,8,1,accent);
        box(34,6,20,2,armor[3]);
        box(11,14,2,1,accent);
        if (name==='ant_queen') {
            box(78,4,10,2,accent);
            box(5,28,15,2,accent);
        }
    }
    save(name,'entity');
}
make();
oval(16,16,12,12,ink);
oval(16,16,10,10,gold[2]);
oval(16,16,8,8,blue[1]);
for (const r of [3,6]) for (let a=0;a<20;a++) dot(16+Math.sin(a)*r,16+Math.cos(a)*r,blue[4]);
stroke(16,16,22,10,mint,2); oval(22,10,1,1,butter);
save('survey_tracker','item');
make();
stroke(4,24,13,9,ink,4); stroke(25,24,17,9,ink,4);
stroke(5,23,13,10,gold[2],2); stroke(25,22,17,10,gold[2],2);
oval(15,15,6,10,ink); oval(15,15,4,8,red[4]); oval(15,14,2,4,butter);
stroke(12,23,19,23,gold[4],2); stroke(14,23,14,28,gold[2],3);
save('mind_controller','item');
make();
stroke(5,27,20,11,ink,4); stroke(6,27,20,11,bark[5],2);
stroke(8,24,11,24,mint);
oval(22,9,8,5,ink); oval(22,8,7,4,red[4]); oval(22,10,5,2,gold[3]);
for (const [x,y] of [[17,7],[23,6],[27,8]]) oval(x,y,1,1,butter);
save('mycelial_scepter','item');
make(640,512,'273141');
for(const [i,sprite] of pack.entries()) {
    for(let j=0;j<sprite.length;j++) if(sprite[j])
        box((i%5)*128+(j%32)*4,Math.floor(i/5)*128+Math.floor(j/32)*4,4,4,sprite[j]);
}
mkdirSync('.local-cache/p0/proxima',{recursive:true});
png('.local-cache/p0/proxima/preview.png');
