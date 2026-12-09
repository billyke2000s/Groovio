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
