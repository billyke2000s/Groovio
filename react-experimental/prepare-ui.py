"""Prepare the exact uploaded React UI, changing branding and the backend boundary only."""
import pathlib, re, subprocess, sys

root=pathlib.Path(sys.argv[1]).resolve()
expected="01e774a3123afab9c196b85953d5067670b9f887"
actual=subprocess.check_output(["git","rev-parse","HEAD^{tree}"],cwd=root,text=True).strip()
if actual!=expected: raise SystemExit("Source tree differs from the supplied ZIP")
if subprocess.check_output(["git","status","--porcelain"],cwd=root,text=True).strip():
    raise SystemExit("Source is not a clean copy of the uploaded client")

palette={
    "#1db954":"#FF7A45","#1ed760":"#FF7A45","#64d26d":"#FF7A45",
    "#21cc44":"#FF7A45","#38ec77":"#FF9B70","#1fdf64":"#FF9B70",
    "#121212":"#0F1115","#181818":"#1A1D23","#1a1a1a":"#1A1D23",
    "#1f1f1f":"#1A1D23","#242424":"#262A33","#282828":"#262A33",
    "#b3b3b3":"#A7ADBA","#000000":"#0F1115"
}
pattern=re.compile("|".join(re.escape(c)+r"(?![0-9a-f])" for c in palette),re.I)
changed=[]
for path in (root/"src").rglob("*"):
    if path.suffix not in {".css",".scss",".tsx",".ts",".svg"}:continue
    original=path.read_text(encoding="utf-8")
    content=pattern.sub(lambda m:palette[m.group(0).lower()],original)
    if path.suffix in {".css",".scss"}:
        content=re.sub(r"@font-face\s*\{[^}]*https://encore\.scdn\.co/[^}]*\}", "",content)
        content=content.replace("SpotifyMixUITitle","GroovioUI").replace("SpotifyMixUI","GroovioUI")
    if path.name=="App.tsx":
        content=content.replace("SpotifyMixUI","GroovioUI")
    if content!=original:
        path.write_text(content,encoding="utf-8");changed.append(str(path.relative_to(root)))

# Original CSS selectors, JSX component trees, sizing, navigation and transitions stay intact.
css=root/"src/styles/App.scss"
css.write_text(css.read_text(encoding="utf-8")+"""
/* Groovio palette and original app font; layout and animation styles above are untouched. */
@font-face { font-family: GroovioUI; src: url('/fonts/Figtree.ttf') format('truetype'); font-weight: 300 900; font-display: swap; }
html, body { color: #F4F5F7; background: #0F1115; }
.bg-black { background-color: #0F1115 !important; }
.text-white { color: #F4F5F7 !important; }
""",encoding="utf-8")

# No Spotify account login or Spotify SDK; only the backend integration changes.
(root/"src/axios.ts").write_text("""import Axios from 'axios';
const axios = Axios.create({ baseURL: '/api', timeout: 30000 });
export default axios;
""",encoding="utf-8")
app=root/"src/App.tsx"
s=app.read_text(encoding="utf-8")
start=s.index("const SpotifyContainer:")
end=s.index("const RoutesComponent",start)
s=s[:start]+"""const SpotifyContainer: FC<{ children: any }> = memo(({ children }) => {
  const dispatch = useAppDispatch();
  useEffect(() => {
    let active = true;
    let timer: ReturnType<typeof setTimeout>;
    dispatch(authActions.fetchUser());
    dispatch(authActions.setPlayerLoaded({ playerLoaded: true }));
    dispatch(spotifyActions.setDeviceId({ deviceId: 'groovio-local' }));
    dispatch(spotifyActions.setActiveDevice({ activeDevice: 'groovio-local', type: 'Computer' }));
    const poll = async () => {
      try {
        const state = await playerService.fetchPlaybackState();
        if (active) dispatch(spotifyActions.setState({ state: state || null }));
      } catch (e) { console.warn('Groovio playback connection:', e); }
      finally { if (active) timer = setTimeout(poll, 500); }
    };
    void poll();
    return () => { active = false; clearTimeout(timer); };
  }, [dispatch]);
  return <>{children}</>;
});

"""+s[end:]
s=s.replace("import { isActiveOnOtherDevice, spotifyActions }", "import { isActiveOnOtherDevice, spotifyActions }")
s=s.replace("import { authActions, loginToSpotify }", "import { authActions }")
s=s.replace("import WebPlayback, { WebPlaybackProps } from './utils/spotify/webPlayback';","import { spotifyActions } from './store/slices/spotify';")
s=s.replace("import { getFromLocalStorageWithExpiry } from './utils/localstorage';","").replace("import { getRefreshToken } from './utils/spotify/login';","").replace("import { Spinner } from './components/spinner/spinner';","")
s=s.replace("const playing = useAppSelector((state) => !state.spotify.state?.paused);","const playing = useAppSelector((state) => state.spotify.state ? !state.spotify.state.paused : undefined);")
app.write_text(s,encoding="utf-8")
auth=root/"src/store/slices/auth.ts"
s=auth.read_text(encoding="utf-8")
start=s.index("export const loginToSpotify")
end=s.index("export const fetchUser",start)
s=s[:start]+"""export const loginToSpotify = createAsyncThunk<{ token?: string; loaded: boolean }>(
  'auth/loginToSpotify', async (_, thunkAPI) => {
    thunkAPI.dispatch(fetchUser());
    return { loaded: true };
  }
);

"""+s[end:]
s=s.replace("import login from '../../utils/spotify/login';","").replace("import axios from '../../axios';","")
s=s.replace("token: getFromLocalStorageWithExpiry('access_token') || undefined,","token: undefined,").replace("import { getFromLocalStorageWithExpiry } from '../../utils/localstorage';","")
auth.write_text(s,encoding="utf-8")
# Remove external SDK and brand links from the document, retain all original app markup.
html=root/"index.html"
s=html.read_text(encoding="utf-8")
s=re.sub(r'<script src="https://sdk\.scdn\.co/spotify-player\.js"></script>\s*<script>.*?</script>',"",s,flags=re.S)
s=re.sub(r'<link\s+rel="stylesheet"\s+href="https://maxcdn\.bootstrapcdn\.com/[^"]+"\s*/>',"",s)
s=s.replace("Spotify Web Player","Groovio Experimental").replace('content="#000000"','content="#0F1115"')
html.write_text(s,encoding="utf-8")
spotify=root/"src/store/slices/spotify.ts"
s=spotify.read_text(encoding="utf-8").replace("'Spotify Web Player'","'Groovio Experimental'")
spotify.write_text(s,encoding="utf-8")
print("Verified exact uploaded tree:",actual)
print("Palette changed:",len(changed),"original source files; no Compose UI replacement.")


# Reuse Groovio's actual Android record mark rather than the reference client's Spotify mark.
mark = '''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><circle cx="32" cy="32" r="30" fill="#FF7A45"/><circle cx="32" cy="32" r="21" fill="none" stroke="#1A0E08" stroke-width="2"/><circle cx="32" cy="32" r="13" fill="none" stroke="#1A0E08" stroke-width="2"/><path fill="#1A0E08" d="M28 25L39 32L28 39Z"/></svg>'''
(root/"public/groovio-mark.svg").write_text(mark,encoding="utf-8")
(root/"src/logo.svg").write_text(mark,encoding="utf-8")
nav=root/"src/components/Layout/components/Navbar/HistoryNavigation.tsx"
s=nav.read_text(encoding="utf-8")
assert "import { FaSpotify } from 'react-icons/fa6';" in s
s=s.replace("import { FaSpotify } from 'react-icons/fa6';","")
s=s.replace("<FaSpotify size={25} fill='white' />","<img src='/groovio-mark.svg' width={25} height={25} alt='Groovio' />")
s=s.replace("window.open('https://github.com/francoborrelli/portfolio', '_blank');","window.location.assign('/');")
s=s.replace("text={t('Source code')}","text={t('Home')}")
nav.write_text(s,encoding="utf-8")
header=root/"src/components/Layout/components/Navbar/Header.tsx"
s=header.read_text(encoding="utf-8").replace("https://github.com/francoborrelli/spotify-react-web-client","https://github.com/billyke2000s/Groovio")
header.write_text(s,encoding="utf-8")
s=html.read_text(encoding="utf-8")
s=re.sub(r'(<link\b[^>]*?href=["\x27])[^"\x27]*favicon[^"\x27]*(["\x27])',r'\g<1>/groovio-mark.svg\2',s)
html.write_text(s,encoding="utf-8")

# The original Home only requested listening history once, which is empty on a
# new profile. Reuse its actual card component and poll while native discovery loads.
home=root/"src/pages/Home/index.tsx"
s=home.read_text(encoding="utf-8")
s=s.replace("const user = useAppSelector((state) => !!state.auth.user);","const user = useAppSelector((state) => !!state.auth.user);\n  const hasTracks = useAppSelector((state) => state.home.topTracks.length > 0);")
s=s.replace("  return <HomePageContainer", """  useEffect(() => {
    if (!user || hasTracks) return;
    const interval = window.setInterval(() => {
      dispatch(homeActions.fetchTopTracks());
    }, 5000);
    return () => window.clearInterval(interval);
  }, [user, hasTracks, dispatch]);

  return <HomePageContainer""")
home.write_text(s,encoding="utf-8")
section=root/"src/pages/Home/container/sections/AllMusicSection.tsx"
s=section.read_text(encoding="utf-8").replace("import { useAppSelector } from '../../../../store/store';","import { useAppDispatch, useAppSelector } from '../../../../store/store';\nimport { homeActions } from '../../../../store/slices/home';")
s=s.replace("  const hasTopTracks = !!topTracks?.length;","  const dispatch = useAppDispatch();\n  const hasTopTracks = !!topTracks?.length;")
s=s.replace("      {user && hasTopTracks ? (","""      {!hasTopTracks ? (
        <Col span={24}>
          <div className='home' role='status' style={{padding: '24px'}}>
            <h2>Discover music</h2>
            <p>Loading songs from Groovio. If no songs appear, check your connection or use Search to find music.</p>
            <button onClick={() => dispatch(homeActions.fetchTopTracks())} style={{color:'#0F1115', background:'#FF7A45', padding:'8px 16px', borderRadius:20}}>Retry</button>
          </div>
        </Col>
      ) : null}
      {user && hasTopTracks ? (""")
section.write_text(s,encoding="utf-8")
card=root/"src/pages/Home/components/topTracks/horizontalCard.tsx"
s=card.read_text(encoding="utf-8")
s=s.replace("{isMobile ? (\n              <p>{item.name}</p>","{isMobile || item.album.id.startsWith('unknown-') ? (\n              <p onClick={onClick} style={{cursor:'pointer'}}>{item.name}</p>")
card.write_text(s,encoding="utf-8")
container=root/"src/pages/Home/container/index.tsx"
s=container.read_text(encoding="utf-8").replace("rgb(66, 32, 35)","rgb(70, 40, 30)").replace("rgb(18, 18, 18)","rgb(15, 17, 21)")
container.write_text(s,encoding="utf-8")
# A null native playback state must show Play, never Pause.
for p in (root/"src").rglob("*.tsx"):
    s=p.read_text(encoding="utf-8")
    new=s.replace("!state.spotify.state?.paused","state.spotify.state?.paused === false")
    if s!=new:p.write_text(new,encoding="utf-8")
