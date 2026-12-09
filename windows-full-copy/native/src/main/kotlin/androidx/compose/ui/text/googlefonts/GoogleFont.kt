package androidx.compose.ui.text.googlefonts
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle

class GoogleFont(val name:String){
    class Provider(val providerAuthority:String,val providerPackage:String,val certificates:Int)
}
/** The same Figtree family is bundled for Windows instead of asking Google Play services. */
fun Font(googleFont:GoogleFont,fontProvider:GoogleFont.Provider,weight:FontWeight):androidx.compose.ui.text.font.Font {
    require(googleFont.name=="Figtree")
    return androidx.compose.ui.text.platform.Font("fonts/Figtree-${weight.weight}.ttf",weight,FontStyle.Normal)
}
