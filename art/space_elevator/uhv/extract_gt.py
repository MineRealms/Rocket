"""Copy existing GTCEu casing swatches into the local Blender reference directory."""
from pathlib import Path
from zipfile import ZipFile
import sys

mapping = {
    'gt_frame': 'solid/machine_casing_sturdy_hsse',
    'gt_zpm': 'voltage/zpm/side',
    'gt_zpm_top': 'voltage/zpm/top',
    'gt_zpm_bottom': 'voltage/zpm/bottom',
    'gt_uvh': 'voltage/uv/side',
    'gt_uvh_top': 'voltage/uv/top',
    'gt_uvh_bottom': 'voltage/uv/bottom',
    'gt_zb': 'battery/zpm_lapotronic/side',
    'gt_zb_top': 'battery/zpm_lapotronic/top',
    'gt_ub': 'battery/uv_lapotronic/side',
    'gt_ub_top': 'battery/uv_lapotronic/top',
    'gt_mk2': 'fusion/fusion_casing_mk2',
    'gt_mk3': 'fusion/fusion_casing_mk3',
    'gt_coil': 'fusion/superconducting_coil',
    'gt_pall': 'solid/machine_casing_palladium_substation',
    'gt_vent': 'hpca/computer_heat_vent_side',
    'gt_cpu': 'hpca/computer_casing/front',
    'gt_assembly': 'mechanic/machine_casing_assembly_control',
    'gt_cold': 'solid/machine_casing_frost_proof',
    'gt_deck': 'solid/machine_casing_clean_stainless_steel',
    'gt_steel': 'solid/machine_casing_solid_steel',
    'gt_robust': 'solid/machine_casing_robust_tungstensteel',
    'gt_drive': 'gearbox/machine_casing_gearbox_tungstensteel',
    'gt_power': 'hpca/high_power_casing',
    'gt_control': 'hpca/advanced_computer_casing/front',
}

if __name__ == '__main__':
    out = Path(__file__).resolve().parent / 'textures'
    out.mkdir(exist_ok=True)
    with ZipFile(sys.argv[1]) as jar:
        for name, path in mapping.items():
            (out / (name + '.png')).write_bytes(jar.read('assets/gtceu/textures/block/casings/' + path + '.png'))
