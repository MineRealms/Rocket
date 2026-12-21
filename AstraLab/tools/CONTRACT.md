Write plain UTF8 modern JS scripts, IIFE, call lab({...}) for each independent system. No imports, network, or DOM. All user-facing strings in natural concise Simplified Chinese. Use source-verified Forge 1.20.1 rules where available. Example structure (invented values):

    (()=>{
    lab({
      id:'lower-kebab',group:'轨道工程',title:'舱段施工',intro:'选择舱段尺寸，用机械臂把材料装到接口上。', // concise overview of gameplay
      source:['docs/40-modular-orbital-station.md','common/src/main/java/.../CabinYard.java'], // real paths relative to the repository root, 1+ source
      note:'限定为……。', // explain what's modeled/approximated/assumed, limitations
      fields:{
        energy:['储能',12000,0,50000,100,'EU'], // [label,default,min,max,step,unit] integer step=1 recommended. Keep results inside the field range.
        shape:['截面','方形',['方形','圆形']], // string select
        sealed:['气密',true], // bool
      },
      presets:[['低电量',{energy:200},1],['缺口',{sealed:false},0]], // overlay on defaults, third index optional = zero-based stage to START at (no prior step side effects). At least 2 BLOCKED cases. Default must PASS to end.
      stats:s=>[['可用',s.energy+' EU'],['舱体',s.shape],['状态',s.sealed?'密封':'泄漏']], // live outputs, 2-4 short pairs
      steps:[
        ['检查外壳', s=>s.sealed?'':'先封闭舱门',s=>'已通过气密检查'], // [short title, check(s) returns falsy when OK or specific Chinese string reason+fix, apply(s) mutates s fields and returns Chinese string result]. No external state, check MUST NOT mutate.
        ['安装',s=>s.energy>=500?'':'至少补至 500 EU',s=>{s.energy-=500;return '完成安装'}],
      ],
      // optional named non-linear operations, same contract as steps, do NOT advance stage. Useful for repair, recharging, experiments.
      actions:[['充电',s=>s.energy===50000?'电量已满':'',s=>{s.energy=50000;return '充满'}]]
    })
    })();

All keys in state must have fields. Scenarios can be manipulated live at any stage. Each system should have its own domain-specific checks, observable state changes and derived calculations, concise failure text, normally 3+ steps. Keep fields focused, ideally 5–12. Choose meaningful stage names and actions such as 即时补给. No fake numbers presented as actual, label lab values and simplified checks in note. When using repo markdown, check for outdated specs. The interface supports direct stage jumps without side effects, restarts, preset, history, export, source links, visual result, etc.
