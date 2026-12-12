// Original 32px art. Run with Node, no external packages or source images.
const fs = require("node:fs"), path = require("node:path"), zlib = require("node:zlib");
const output = path.join(__dirname, "../forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures");
const pixels = Buffer.alloc(4096);
const images = [];
function u32(n) { let b = Buffer.alloc(4); b.writeUInt32BE(n >>> 0); return b; }
function chunk(type, data) {
    const bytes = Buffer.concat([Buffer.from(type), data]);
    let crc = -1;
    for (let value of bytes) {
        crc ^= value;
        for (let i=0;i<8;i++) crc = crc >>> 1 ^ (crc & 1 ? 0xedb88320 : 0);
    }
    return Buffer.concat([u32(data.length), bytes, u32(~crc)]);
}
function png(data,w,h) {
    const lines = [];
    for(let y=0;y<h;y++) lines.push(Buffer.from([0]),data.subarray(y*w*4,(y+1)*w*4));
    return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
        chunk('IHDR',Buffer.concat([u32(w),u32(h),Buffer.from([8,6,0,0,0])])),
        chunk('IDAT',zlib.deflateSync(Buffer.concat(lines))),chunk('IEND',Buffer.alloc(0))]);
}
function save(id) {
    fs.writeFileSync(path.join(output,id+".png"),png(pixels,32,32));
    images.push(Buffer.from(pixels));
    pixels.fill(0);
}
function px(x,y,c) {
    x=Math.round(x); y=Math.round(y);
    if(x>=0&&y>=0&&x<32&&y<32) pixels.writeUInt32BE((parseInt(c,16)*256+255)>>>0,(32*y+x)*4);
}
function rect(x,y,w,h,c) {
    for(let a=0;a<w;a++) for(let b=0;b<h;b++) px(x+a,y+b,c);
}
function line(x,y,u,v,c) {
    const n=Math.max(1,Math.abs(u-x),Math.abs(v-y));
    for(let i=0;i<=n;i++) px(x+(u-x)*i/n,y+(v-y)*i/n,c);
}
const jade=['202436','214348','2e6a5d','62a271','b5d479'];
const gold=['52202a','a33329','e96629','ffad37','ffeb94'];
const plum=['30182a','6a2b42','ad4850','df7860','f2bc78'];
const bread=['512736','9f4935','d98649','efaf62','ffdd8f'];
const iron=['33202b','653436','9e5039','d97b4e','ffbc70'];
const dusk=['2e203c','623156','a44874','e56a83','ffc183'];
function oval(x,y,w,h,p) {
    for(let i=-w;i<=w;i++) for(let j=-h;j<=h;j++) {
        const d=(i/w)**2+(j/h)**2;
        if(d>1.04) continue;
        const rim=(Math.abs(i)+.9)**2/w**2+(Math.abs(j)+.9)**2/h**2;
        const light=(i/w+j/h);
        px(x+i,y+j,p[rim>1.06?0:light>.55?1:light>-.32?2:3]);
    }
    if(w>=3&&h>=3) line(x-Math.floor(w*.5),y-1,x-1,y-Math.floor(h*.6),p[4]);
}
function leaf(x,y,side,len,rise) {
    for(let i=0;i<=len;i++){
        const pad=Math.round(Math.sin(Math.PI*i/len)*len*.31);
        const a=x+i*side, b=y-Math.round(rise*i/len)-Math.round(Math.sin(Math.PI*i/len)*2);
        for(let j=-pad;j<=pad;j++) px(a,b+j,j===0?jade[4]:j===pad?jade[0]:j>0?jade[1]:j===-pad?jade[2]:jade[3]);
    }
}
function fruit(x,y,w) {
    oval(x,y,w,w+1,gold);
    for (let i=-1;i<=1;i+=2) {
        line(x+i,y-w+1,x+i*(w-1),y+1,gold[1]);
        line(x+i*(w-1),y+1,x+i,y+w,gold[2]);
        line(x,y-w-1,x+i*(w-1),y-w+1,jade[2]);
    }
    line(x,y-w+2,x,y+1,gold[4]);
}
for(const vine of [true,false])for(let age=0;age<8;age++){
    const top=27-age*(vine?3:2);
    for(let y=top;y<32;y++){
        const x=15+Math.round(Math.sin(y*.38)*1.5);
        rect(x-1,y,3,1,jade[0]);px(x,y,jade[3]);px(x-1,y,jade[4]);
    }
    const count=2+Math.ceil(age*.8);
    for(let i=0;i<count;i++) {
        let y=29-Math.round((29-top)*i/count), x=15+Math.round(Math.sin(y*.38)*1.5);
        leaf(x,y,i%2?-1:1,Math.round((vine?4:5)+age*1.08-i*.44),vine?3:5);
    }
    if(vine && age>=4) {
        for(const [x,y,at] of [[9,21,4],[22,15,5],[11,8,6]]){
            if(age<at) continue;
            line(15,y-5,x,y-4,jade[2]);line(x,y-4,x,y,jade[4]);
            if(age>=6)fruit(x,y,age===7?4:3);else oval(x,y,2,3,age===4?jade:gold);
        }
    }
    if(!vine && age>=4){
        oval(14,31,age-1,age-2,plum);
        if(age>5)oval(21,31,age-3,age-3,plum);
        for(const dx of [-4,0,5]){
            line(15,top+5,15+dx,top,jade[3]);
            oval(15+dx,top,2,2,age===7?dusk:bread);
            px(15+dx,top,'fff5bd');
        }
    }
    save('block/martian_'+(vine?'lantern':'tuber')+'_crop_'+age);
}
let seed=96321;
function rand(n) { seed=seed*16807%2147483647;return seed%n; }
function marl(){
    rect(0,0,32,32,'693336');
    for(let i=0;i<248;i++){
        const x=rand(32),y=rand(32),w=1+rand(5);
        const c=['532938','7a3e38','9d5143','b4604d','823e36'][rand(5)];
        for(let j=0;j<w;j++)px((x+j)%32,y,c);
    }
    for(let i=0;i<16;i++){
        const x=rand(32),y=rand(32);
        rect(x,y,2,1,'e6ab81');px(x+1,y-1,'ffddaf');px(x+2,y,'b06a52');
    }
}
marl();save('block/martian_salt_marl');
function frame(){
    rect(0,0,32,32,iron[0]);rect(1,1,30,30,iron[3]);rect(2,2,29,29,iron[1]);
    rect(3,3,26,26,iron[2]);rect(4,4,24,24,iron[0]);
    for(let x of [2,27])for(let y of [2,27]){
        rect(x,y,3,3,iron[0]);rect(x,y,2,2,'b8a68f');px(x,y,'f5d49d');
    }
}
marl();const dirt=Buffer.from(pixels);frame();
for(let y=5;y<27;y++)for(let x=5;x<27;x++) {
    let i=4*(y*32+x);
    if(x===6||x===25)px(x,y,'66b5ad');
    else dirt.copy(pixels,i,i,i+4);
}
save('block/martian_hydroponic_bed_top');
for(let n=0;n<=4;n++){
    frame();rect(5,5,22,22,'3c2930');
    for(let x of [6,10,14]){
        rect(x,7,3,18,iron[2]);rect(x,7,1,16,iron[3]);rect(x,7,3,1,iron[4]);
    }
    rect(18,6,8,20,'170f20');
    for(let k=0;k<4;k++){
        rect(19,21-k*4,6,3,k<n?'359297':'4e3a42');
        rect(19,21-k*4,5,1,k<n?'93fff0':'74535a');
    }
    save('block/martian_hydroponic_bed_'+n);
}
for (let [x,y] of [[8,19],[15,13],[22,19],[15,24]]) oval(x,y,3,4,bread);
leaf(13,8,1,10,3);save('item/martian_lantern_seeds');
oval(11,20,8,8,plum);oval(19,13,9,8,plum);
for(let [x,y] of [[12,22],[18,12],[23,15],[17,9],[8,20]])rect(x,y,2,1,plum[1]);
save('item/martian_salt_tuber');
fruit(15,17,10);leaf(15,8,1,10,4);leaf(15,8,-1,8,1);save('item/martian_lantern_fruit');
for(let [x,y] of [[10,12],[17,17],[22,22]]){
    oval(x,y,8,6,plum);oval(x,y-1,7,4,bread);rect(x-2,y-2,4,1,'ffdb91');
}
save('item/martian_tuber_slices');
oval(15,17,13,10,plum);oval(15,15,11,7,bread);
for(let i=0;i<18;i++)rect(8+rand(14),11+rand(9),2,1,['fcc682','a8633d','fff1b3','89ac5a'][rand(4)]);
save('item/martian_baked_tuber');
oval(15,18,13,10,iron);oval(15,15,14,7,iron);oval(15,14,12,5,gold);
for(let i=0;i<26;i++)rect(7+rand(16),11+rand(7),2,2,['ffc582','da6728','ffebac','87ac55'][rand(4)]);
for(let x of [10,15,21]){line(x,8,x+2,6,'edd7c1');line(x+2,5,x,3,'fff5e0');}
save('item/martian_stew');
oval(15,18,13,8,bread);oval(15,16,13,7,jade);oval(15,14,13,6,plum);oval(15,12,13,7,bread);
for(let i=0;i<12;i++)rect(8+rand(15),8+rand(7),2,1,'ffe7aa');
save('item/martian_pita');
for(let k=0;k<2;k++){
    const x=4+k*8,y=12+k*10;
    for(let j=0;j<10;j++)line(x,y+j,x+11,y+j-7,dusk[j===0?0:j<4?3:j===9?0:2]);
    oval(x+11,y-2,5,6,dusk);oval(x+11,y-2,3,4,gold);rect(x+10,y-3,2,3,dusk[1]);
}
save('item/dusk_fruit_leather');
if(process.argv[2]) {
    const w=8*96,h=4*96, data=Buffer.alloc(w*h*4);
    for(let y=0;y<h;y++)for(let x=0;x<w;x++){
        const img=images[Math.floor(x/96)+Math.floor(y/96)*8], src=(Math.floor(x/3)%32+32*(Math.floor(y/3)%32))*4, dst=(x+w*y)*4;
        data.writeUInt32BE(img&&img[src+3]?img.readUInt32BE(src):0x202b36ff,dst);
    }
    fs.writeFileSync(process.argv[2],png(data,w,h));
}
