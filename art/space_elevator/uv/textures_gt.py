from pathlib import Path
import sys,zipfile,struct
dest=Path(__file__).resolve().parent/'textures'
dest.mkdir(exist_ok=True)
ids={'case':'voltage/uv/side','vent':'pipe/machine_casing_grate','power':'hpca/high_power_casing','control':'hpca/advanced_computer_casing/front','port':'gearbox/machine_casing_gearbox_tungstensteel','armor':'solid/machine_casing_robust_tungstensteel','deck':'solid/machine_casing_stable_titanium'}
with zipfile.ZipFile(sys.argv[1]) as jar:
    for name,part in ids.items():
        data=jar.read('assets/gtceu/textures/block/casings/'+part+'.png')
        print(name,struct.unpack('>2I',data[16:24]))
        (dest/(name+'.png')).write_bytes(data)
