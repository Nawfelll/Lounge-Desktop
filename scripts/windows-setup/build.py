"""Build the single per-user Windows distribution from createReleaseDistributable."""
from pathlib import Path
import hashlib, os, subprocess, sys, zipfile

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[1]
APP = PROJECT / 'composeApp'
OLD = HERE.parent / 'windows-portable'
VERSION = '3.0.6'
CSC = Path(os.environ['WINDIR']) / 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
ICON = APP / 'src/desktopMain/resources/icons/nawflix-app-icon.ico'
NAME = f'Lounge-Installation-{VERSION}-Windows-x64.exe'
APP_IMAGE = APP / 'build/compose/binaries/main-release/app/Lounge'

def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def compile_exe(work, dest, mode, resources, preview=False):
    flags = ['/nologo','/platform:x64','/optimize','/codepage:65001','/win32icon:'+str(ICON),
        '/lib:'+str(CSC.parent/'WPF'),'/reference:PresentationCore.dll','/reference:PresentationFramework.dll',
        '/reference:WindowsBase.dll','/reference:System.Xaml.dll','/reference:Microsoft.CSharp.dll',
        '/reference:System.IO.Compression.dll','/out:'+str(dest)]
    src = [HERE/'Layout.cs']
    defines = ['INSTALLED']
    if os.environ.get('LOUNGE_SYNC_TEST')=='1':
        defines.append('SYNC_TEST')
    if mode=='test':
        flags += ['/target:exe']
        src += [HERE/'Install.cs', OLD/'PortableScope.cs', HERE/'Tests.cs']
        defines.append('FIXTURE')
    else:
        flags += ['/target:winexe']
        src += [OLD/'Moka.cs', HERE/'Wizard.cs']
        resources = dict(resources, moka=OLD/'Moka-Salut.png')
        if mode=='setup':
            defines.append('SETUP')
            src.append(HERE/'Install.cs')
        else:
            src.append(OLD/'PortableScope.cs')
    if preview:
        defines.append('PREVIEW')
    flags.append('/define:'+';'.join(defines))
    flags.extend('/resource:'+str(file)+','+name for name,file in resources.items())
    subprocess.run([CSC,*flags,*src],cwd=work,check=True)
    if preview:
        subprocess.run([dest],cwd=work,check=True)

def build(work,output):
    if f'VERSION_NAME={VERSION}' not in (APP/'Configuration/DesktopVersion.properties').read_text().splitlines():
        raise ValueError('Version mismatch')
    if 'java-options=-Djpackage.app-version='+VERSION not in (APP_IMAGE/'app/Lounge.cfg').read_text(encoding='utf-8').splitlines():
        raise ValueError('Wrong launcher version')
    files = {}
    for file in sorted(APP_IMAGE.rglob('*')):
        if file.lstat().st_file_attributes & 0x400:
            raise ValueError('Unexpected reparse point')
        if not file.is_file():
            continue
        rel = str(file.relative_to(APP_IMAGE))
        if rel!='Lounge.exe' and not rel.startswith(('app\\','runtime\\')):
            raise ValueError(rel)
        if rel in files: raise ValueError(rel)
        files[rel]=file
    if len(files)<200 or 'Lounge.exe' not in files: raise ValueError('Incomplete application')
    marker=work/'identity.txt'
    marker.write_text('Lounge Desktop '+VERSION+(' / sync-test / ' if os.environ.get('LOUNGE_SYNC_TEST')=='1' else ' / ')+digest(files[r'app\Lounge.cfg']), encoding='ascii')
    files['.lounge-install']=marker
    def line(name,file):
        return digest(file).upper()+'\t'+str(file.stat().st_size)+'\t'+name+'\n'
    rows=''.join(line(name,file) for name,file in files.items())
    manifest=work/'contents.txt'
    manifest.write_text(rows,encoding='utf-8')
    tool=work/'Lounge.Maintenance.exe'
    compile_exe(work,tool,'maintenance',{'contents':manifest})
    files[r'app\Lounge.Maintenance.exe']=tool
    all_files=work/'setup-list.txt'
    all_files.write_text(rows+line(r'app\Lounge.Maintenance.exe',tool),encoding='utf-8')
    payload=work/'payload.zip'
    with zipfile.ZipFile(payload,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=5) as z:
        for name,file in files.items():
            z.write(file,name)
    output.mkdir(parents=True,exist_ok=True)
    setup=output/NAME
    compile_exe(work,setup,'setup',{'setup-list':all_files,'package':payload})
    (output/'SHA256-Windows.txt').write_text(digest(setup)+'  '+NAME+'\n',encoding='ascii')
    print(setup,setup.stat().st_size, digest(setup))
    # Temporary build payload only. The setup already embeds its own copy.
    payload.unlink()

if __name__=='__main__':
    mode,work,output=sys.argv[1:]
    work,output=Path(work).resolve(),Path(output).resolve()
    work.mkdir(parents=True,exist_ok=True)
    if mode=='preview':
        for kind in ['setup','maintenance']:
            compile_exe(work,work/('preview-'+kind+'.exe'),kind,{},preview=True)
    elif mode=='build':
        build(work,output)
    elif mode=='test':
        import uuid
        fixture=Path(os.environ['TEMP'])/('fixture-'+uuid.uuid4().hex)
        fixture.mkdir()
        runner=fixture/'Test.exe'
        compile_exe(work,runner,'test',{'contents':work/'contents.txt'})
        subprocess.run([runner, output/NAME],cwd=fixture,check=True)
    else:
        raise ValueError(mode)
