package com.example.simo

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class ChatMessage(val text: String, val isUser: Boolean)

class ChatAdapter(
    private val messages: MutableList<ChatMessage>,
    private val onPlayClick: (String) -> Unit
) : RecyclerView.Adapter<ChatAdapter.ChatViewHolder>() {

    class ChatViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvMessage)
        val btnPlay: ImageButton = view.findViewById(R.id.btnPlayMessage)
        val container: LinearLayout = view.findViewById(R.id.messageContainer)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return ChatViewHolder(view)
    }

    override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
        val msg = messages[position]
        holder.tvMessage.text = msg.text
        
        if (msg.isUser) {
            holder.container.gravity = android.view.Gravity.END
            // Put play button to the left of text for user messages
            holder.container.orientation = LinearLayout.HORIZONTAL
            holder.btnPlay.visibility = View.VISIBLE
            
            holder.tvMessage.setBackgroundResource(R.drawable.rounded_message_user)
            holder.tvMessage.setTextColor(android.graphics.Color.WHITE)
        } else {
            holder.container.gravity = android.view.Gravity.START
            // Put play button to the right of text for other messages
            holder.container.orientation = LinearLayout.HORIZONTAL
            // Reverse order if needed, but for now simple start/end
            holder.btnPlay.visibility = View.VISIBLE
            
            holder.tvMessage.setBackgroundResource(R.drawable.rounded_message_other)
            holder.tvMessage.setTextColor(android.graphics.Color.BLACK)
        }

        holder.btnPlay.setOnClickListener {
            onPlayClick(msg.text)
        }
    }

    override fun getItemCount() = messages.size
}

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var etInputText: EditText
    private lateinit var btnSpeak: ImageButton
    private lateinit var btnDownload: Button
    private lateinit var btnSave: Button
    private lateinit var btnVoice: Button
    private lateinit var rvChat: RecyclerView
    
    private val messages = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter
    
    private var isTtsReady = false
    private var pendingFileName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom + ime.bottom)
            insets
        }

        etInputText = findViewById(R.id.etInputText)
        btnSpeak = findViewById(R.id.btnSpeak)
        btnDownload = findViewById(R.id.btnDownload)
        btnSave = findViewById(R.id.btnSave)
        btnVoice = findViewById(R.id.btnVoice)
        rvChat = findViewById(R.id.rvChat)

        adapter = ChatAdapter(messages) { textToPlay ->
            playTts(textToPlay)
        }
        
        rvChat.layoutManager = LinearLayoutManager(this)
        rvChat.adapter = adapter

        rvChat.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom < oldBottom && messages.isNotEmpty()) {
                rvChat.postDelayed({
                    rvChat.smoothScrollToPosition(messages.size - 1)
                }, 100)
            }
        }

        // Inisialisasi TextToSpeech
        tts = TextToSpeech(this, this)

        btnSpeak.setOnClickListener {
            sendMessage()
        }

        btnDownload.setOnClickListener {
            val installIntent = android.content.Intent()
            installIntent.action = TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA
            startActivity(installIntent)
        }

        btnSave.setOnClickListener {
            saveToFile()
        }

        btnVoice.setOnClickListener {
            showVoiceSelectionDialog()
        }
    }

    private fun playTts(text: String) {
        if (!isTtsReady) return
        val params = Bundle()
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "idSpeak")
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "idSpeak")
    }

    private fun sendMessage() {
        if (!isTtsReady) {
            Toast.makeText(this, "Mesin suara sedang disiapkan...", Toast.LENGTH_SHORT).show()
            return
        }

        val text = etInputText.text.toString().trim()
        if (text.isNotEmpty()) {
            messages.add(ChatMessage(text, true))
            adapter.notifyItemInserted(messages.size - 1)
            rvChat.scrollToPosition(messages.size - 1)
            etInputText.text.clear()

            // Opsi: Mainkan otomatis saat dikirim (user request "putar sendiri", 
            // tapi biasanya tetap dimainkan saat kirim. Jika ingin HANYA manual, 
            // hapus baris playTts di bawah ini)
            playTts(text)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("id", "ID"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault())
            }
            isTtsReady = true
            setupTtsListener()
        } else {
            isTtsReady = false
            Log.e("TTS", "Inisialisasi Gagal!")
        }
    }

    private fun setupTtsListener() {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            
            override fun onDone(utteranceId: String?) {
                runOnUiThread {
                    if (utteranceId == "idSave") {
                        pendingFileName?.let { fileName ->
                            val tempFile = File(externalCacheDir, "temp_audio.wav")
                            val success = moveFileToPublicMusic(tempFile, fileName)
                            if (success) {
                                Toast.makeText(this@MainActivity, "Berhasil simpan: $fileName", Toast.LENGTH_SHORT).show()
                            }
                        }
                        pendingFileName = null
                    }
                }
            }

            override fun onError(utteranceId: String?) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Gagal memproses suara", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun showVoiceSelectionDialog() {
        if (!isTtsReady) return
        val voices = tts.voices
        if (voices == null || voices.isEmpty()) {
            Toast.makeText(this, "Tidak ada pilihan suara tambahan", Toast.LENGTH_SHORT).show()
            return
        }
        val indoVoices = voices.filter { it.locale.language == "id" }.toList()
        if (indoVoices.isEmpty()) {
            Toast.makeText(this, "Hanya ada satu suara standar Bahasa Indonesia", Toast.LENGTH_SHORT).show()
            return
        }
        val voiceNames = indoVoices.map { it.name }.toTypedArray()
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Pilih Pengisi Suara")
        builder.setItems(voiceNames) { _, which ->
            val selectedVoice = indoVoices[which]
            tts.voice = selectedVoice
            Toast.makeText(this, "Suara diubah ke: ${selectedVoice.name}", Toast.LENGTH_SHORT).show()
        }
        builder.show()
    }

    private fun saveToFile() {
        if (!isTtsReady) return
        val text = etInputText.text.toString().trim()
        if (text.isEmpty() && messages.isNotEmpty()) {
            val lastText = messages.last().text
            showSaveDialog(lastText)
        } else if (text.isNotEmpty()) {
            showSaveDialog(text)
        } else {
            Toast.makeText(this, "Ketik sesuatu untuk disimpan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSaveDialog(text: String) {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Beri Nama File")
        val input = EditText(this)
        input.hint = "nama_file"
        builder.setView(input)
        builder.setPositiveButton("Simpan") { _, _ ->
            var fileName = input.text.toString().trim()
            if (fileName.isEmpty()) fileName = "audio_${System.currentTimeMillis()}"
            if (!fileName.endsWith(".wav")) fileName += ".wav"
            performSave(text, fileName)
        }
        builder.setNegativeButton("Batal") { dialog, _ -> dialog.cancel() }
        builder.show()
    }

    private fun performSave(text: String, fileName: String) {
        val tempFile = File(externalCacheDir, "temp_audio.wav")
        pendingFileName = fileName
        val params = Bundle()
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "idSave")
        tts.synthesizeToFile(text, params, tempFile, "idSave")
    }

    private fun moveFileToPublicMusic(sourceFile: File, fileName: String): Boolean {
        return try {
            val contentValues = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/SimoAudio")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }
            val uri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, contentValues)
            uri?.let { destinationUri ->
                contentResolver.openOutputStream(destinationUri)?.use { output ->
                    FileInputStream(sourceFile).use { it.copyTo(output) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    contentResolver.update(destinationUri, contentValues, null, null)
                }
                true
            } ?: false
        } catch (e: Exception) { false }
    }

    override fun onDestroy() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
