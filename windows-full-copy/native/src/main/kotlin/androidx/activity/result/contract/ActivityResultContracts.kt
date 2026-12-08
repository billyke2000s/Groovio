package androidx.activity.result.contract

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import java.io.File
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter

abstract class ActivityResultContract<I,O> {
    abstract fun perform(context:Context,input:I):O
}
object ActivityResultContracts {
    class RequestPermission:ActivityResultContract<String,Boolean>() {
        override fun perform(context:Context,input:String)=ContextCompat.checkSelfPermission(context,input)==PackageManager.PERMISSION_GRANTED
    }
    class OpenMultipleDocuments:ActivityResultContract<Array<String>,List<Uri>>() {
        override fun perform(context:Context,input:Array<String>):List<Uri> {
            val picker=JFileChooser().apply{
                isMultiSelectionEnabled=true
                if(input.any{it.startsWith("audio/")})fileFilter=FileNameExtensionFilter("Audio files","mp3","flac","wav","ogg","opus","m4a","aac","webm","mp4")
            }
            if(picker.showOpenDialog(null)!=JFileChooser.APPROVE_OPTION)return emptyList()
            return picker.selectedFiles.map{context.contentResolver.grantSelectedFile(it)}
        }
    }
    class OpenDocument:ActivityResultContract<Array<String>,Uri?>() {
        override fun perform(context:Context,input:Array<String>):Uri? {
            val picker=JFileChooser().apply{
                if(input.any{it=="application/json"})fileFilter=FileNameExtensionFilter("JSON backup","json")
            }
            if(picker.showOpenDialog(null)!=JFileChooser.APPROVE_OPTION)return null
            return context.contentResolver.grantSelectedFile(picker.selectedFile)
        }
    }
    class CreateDocument(private val mime:String):ActivityResultContract<String,Uri?>() {
        override fun perform(context:Context,input:String):Uri? {
            val picker=JFileChooser().apply{selectedFile=File(input);if(mime=="application/json")fileFilter=FileNameExtensionFilter("JSON backup","json")}
            if(picker.showSaveDialog(null)!=JFileChooser.APPROVE_OPTION)return null
            val file=picker.selectedFile
            if(file.exists() && JOptionPane.showConfirmDialog(null,"Replace the selected file?","Groovio",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return null
            return context.contentResolver.grantSelectedFile(file,true)
        }
    }
    class StartActivityForResult:ActivityResultContract<Intent,Unit>() {
        override fun perform(context:Context,input:Intent){context.startActivity(input)}
    }
}
