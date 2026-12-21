"""Recompute lab telemetry from the adjacent, unmodified Java sources."""
from pathlib import Path
import os, subprocess as sp, tempfile
base = Path(__file__).resolve().parents[1]
src = Path(os.environ.get('ROCKET_SOURCE',base.parent))/'common/src/main/java/cn/minerealms/ImmersiveAstra/hv'
cache = Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))
jdk = Path(os.environ.get('ASTRA_LAB_JDK') or next((cache/'jdks').glob('*-17-*')))/'bin'
libs = cache/'caches/modules-2/files-2.1/org.hipparchus'
cp = os.pathsep.join(str(next((libs/('hipparchus-'+key)/'3.1').glob('*/*-3.1.jar'))) for key in ('ode','core'))
with tempfile.TemporaryDirectory() as tmp:
    sp.run([jdk/'javac','-encoding','UTF-8','-d',tmp,'-cp',cp,*(src/(x+'.java') for x in ['HvFlightComputer','HvCargo','HvPropulsion','HvVehicle']),base/'tools/Trace.java'],check=True)
    result = sp.check_output([jdk/'java','-Xmx256m','-cp',tmp+os.pathsep+cp,'Trace'])
    (base/'assets/flight.js').write_bytes(result)
