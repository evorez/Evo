package com.evo.evorez

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.evo.evorez.databinding.ActivitySavedPasswordsBinding
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.security.PasswordVault
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.FontManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class SavedPasswordsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PROFILE_ID = "extra_profile_id"
    }

    private lateinit var binding: ActivitySavedPasswordsBinding
    private lateinit var prefs: PrefsManager
    private val profileId: String by lazy {
        intent.getStringExtra(EXTRA_PROFILE_ID)?.takeIf { it.isNotBlank() }
            ?: ProfileManager.getActiveProfileId(this)
    }
    private var isUnlocked = false
    private var isPromptShowing = false
    private val revealedIds = HashSet<String>()
    private var allCredentials: List<PasswordVault.SavedCredential> = emptyList()
    private var searchQuery: String = ""

    @Suppress("DEPRECATION")
    private val keyguardFallbackLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            onVaultUnlocked()
        } else {
            showLockedState("Verification cancelled. Tap below to unlock.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivitySavedPasswordsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        applyVisualTheme()
        setupListeners()

        binding.switchSaveAutofill.isChecked = prefs.autofillPasswordsEnabled
        requestBiometricUnlock()
    }

    override fun onResume() {
        super.onResume()
        FontManager.applyToViewTree(window.decorView, this)
    }

    override fun onRestart() {
        super.onRestart()
        if (!isUnlocked && !isPromptShowing) {
            requestBiometricUnlock()
        }
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.savedPasswordsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.savedPasswordsRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.scrollUnlockedContent.updatePadding(bottom = bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.savedPasswordsRoot)
    }

    private fun isNightUi(): Boolean {
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM ->
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun activeAccentColor(isNight: Boolean): Int {
        return EvoThemeTokens.accentColor(prefs.accentTheme, isNight)
    }

    private fun applyVisualTheme() {
        val isNight = isNightUi()
        val accent = activeAccentColor(isNight)
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val density = resources.displayMetrics.density
        val bgColor = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val primaryText = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)

        binding.savedPasswordsRoot.setBackgroundColor(bgColor)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        binding.cardBiometricGate.background = if (glassPalette != null) EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f) else EvoGlassHelper.makeGlassSurface(this, isNight, 22f, accent)
        binding.cardVaultControls.background = if (glassPalette != null) EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f) else EvoGlassHelper.makeGlassSurface(this, isNight, 22f, accent)
        binding.searchPasswordsBar.background = if (glassPalette != null) EvoThemeTokens.makeGlassDrawable(glassPalette, density, 16f) else EvoGlassHelper.makeGlassSurface(this, isNight, 16f, accent)

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.savedPasswordsChrome,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor,
            skipIds = setOf(R.id.passwordsListContainer)
        )

        val btnBg = if (accent == Color.WHITE && isNight) Color.WHITE else accent
        val btnFg = if (accent == Color.WHITE && isNight) Color.BLACK else Color.WHITE
        binding.btnUnlockVault.backgroundTintList = ColorStateList.valueOf(btnBg)
        binding.btnUnlockVault.setTextColor(btnFg)

        if (isUnlocked) {
            renderPasswordsList()
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnUnlockVault.setOnClickListener { requestBiometricUnlock() }

        binding.switchSaveAutofill.setOnCheckedChangeListener { _, checked ->
            prefs.autofillPasswordsEnabled = checked
        }

        binding.rowNeverSavedSites.setOnClickListener {
            showNeverSavedSitesDialog()
        }

        binding.btnDeleteAll.setOnClickListener {
            if (allCredentials.isEmpty()) return@setOnClickListener
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle("Delete all saved passwords?")
                .setMessage("This permanently removes all ${allCredentials.size} saved login(s) from Evo's encrypted vault.")
                .setPositiveButton("Delete All") { _, _ ->
                    PasswordVault.deleteAllCredentials(this, profileId)
                    revealedIds.clear()
                    reloadVaultData()
                    Toast.makeText(this, "All saved passwords deleted", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
            FontManager.showStyled(builder, this, "SavedPasswordsActivity.DeleteAll")
        }

        binding.etFilterPasswords.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                if (isUnlocked) renderPasswordsList()
            }
        })
    }

    private fun requestBiometricUnlock() {
        if (isPromptShowing) return
        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val bm = BiometricManager.from(this)
        val status = try {
            bm.canAuthenticate(authenticators)
        } catch (_: Exception) {
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
        }

        if (status == BiometricManager.BIOMETRIC_SUCCESS) {
            launchBiometricPrompt(authenticators)
            return
        }

        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure == true) {
            try {
                @Suppress("DEPRECATION")
                val intent = km.createConfirmDeviceCredentialIntent(
                    "Unlock Saved Passwords",
                    "Verify your device lock to view saved credentials"
                )
                if (intent != null) {
                    keyguardFallbackLauncher.launch(intent)
                    return
                }
            } catch (_: Exception) {
            }
        }

        // Device has neither biometrics nor a screen lock configured.
        binding.tvNoDeviceLockWarning.visibility = View.VISIBLE
        onVaultUnlocked()
    }

    private fun launchBiometricPrompt(authenticators: Int) {
        isPromptShowing = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isPromptShowing = false
                    onVaultUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    isPromptShowing = false
                    if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                        errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL
                    ) {
                        binding.tvNoDeviceLockWarning.visibility = View.VISIBLE
                        onVaultUnlocked()
                    } else {
                        showLockedState("Verification required to view saved passwords.")
                    }
                }

                override fun onAuthenticationFailed() {
                    // BiometricPrompt stays open and shows retry feedback.
                }
            }
        )

        val info = try {
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Saved Passwords")
                .setSubtitle("Verify with Fingerprint, Face, or Device PIN")
                .setAllowedAuthenticators(authenticators)
                .build()
        } catch (_: Exception) {
            isPromptShowing = false
            showLockedState("Authentication unavailable on this device.")
            return
        }

        try {
            prompt.authenticate(info)
        } catch (_: Exception) {
            isPromptShowing = false
            showLockedState("Unable to start biometric prompt.")
        }
    }

    private fun showLockedState(message: String) {
        isUnlocked = false
        binding.layoutBiometricGate.visibility = View.VISIBLE
        binding.scrollUnlockedContent.visibility = View.GONE
        binding.btnDeleteAll.visibility = View.GONE
        binding.tvBiometricGateDesc.text = message
    }

    private fun onVaultUnlocked() {
        isUnlocked = true
        binding.layoutBiometricGate.visibility = View.GONE
        binding.scrollUnlockedContent.visibility = View.VISIBLE
        reloadVaultData()
    }

    private fun reloadVaultData() {
        allCredentials = PasswordVault.getAllCredentials(this, profileId)
        val neverCount = PasswordVault.getNeverSavedDomains(this, profileId).size
        binding.tvNeverSavedCount.text = when (neverCount) {
            0 -> "None excluded"
            1 -> "1 excluded site"
            else -> "$neverCount excluded sites"
        }
        binding.btnDeleteAll.visibility = if (isUnlocked && allCredentials.isNotEmpty()) View.VISIBLE else View.GONE
        renderPasswordsList()
    }

    private fun renderPasswordsList() {
        val container = binding.passwordsListContainer
        container.removeAllViews()

        val q = searchQuery.lowercase(Locale.US)
        val filtered = if (q.isEmpty()) {
            allCredentials
        } else {
            allCredentials.filter {
                it.domain.lowercase(Locale.US).contains(q) ||
                    it.username.lowercase(Locale.US).contains(q)
            }
        }

        binding.tvPasswordsCount.text = if (filtered.size == 1) {
            "1 SAVED PASSWORD"
        } else {
            "${filtered.size} SAVED PASSWORDS"
        }
        binding.tvPasswordsEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE

        val isNight = isNightUi()
        val accent = activeAccentColor(isNight)
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val primary = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val danger = Color.parseColor("#FF453A")
        val density = resources.displayMetrics.density
        val dateFormatter = DateFormat.getDateInstance(DateFormat.MEDIUM)

        filtered.forEach { item ->
            val revealed = item.id in revealedIds
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = if (glassPalette != null) {
                    EvoThemeTokens.makeGlassDrawable(glassPalette, density, 18f)
                } else {
                    EvoGlassHelper.makeGlassSurface(this@SavedPasswordsActivity, isNight, 18f, accent)
                }
                setPadding(
                    (16 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (10 * density).toInt()
                }
            }

            // Header row: domain + date + delete icon
            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val domainCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            domainCol.addView(TextView(this).apply {
                text = item.domain
                textSize = 15f
                FontManager.applyTextStyle(this, this@SavedPasswordsActivity, weight = 700)
                setTextColor(primary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (item.updatedAt > 0L) {
                domainCol.addView(TextView(this).apply {
                    text = "Saved ${dateFormatter.format(Date(item.updatedAt))}"
                    textSize = 11.5f
                    setTextColor(secondary)
                    FontManager.applyTextStyle(this, this@SavedPasswordsActivity, weight = 400)
                })
            }
            val btnDelete = ImageButton(this).apply {
                val sz = (36 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = ContextCompat.getDrawable(
                    this@SavedPasswordsActivity,
                    resolveSelectableBorderless()
                )
                setImageResource(R.drawable.ic_delete)
                imageTintList = ColorStateList.valueOf(danger)
                contentDescription = "Delete credential"
                val pad = (8 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    val builder = MaterialAlertDialogBuilder(this@SavedPasswordsActivity)
                        .setTitle("Delete password for ${item.domain}?")
                        .setMessage(
                            if (item.username.isNotBlank()) "Remove login for ${item.username}?"
                            else "Remove this saved password?"
                        )
                        .setPositiveButton("Delete") { _, _ ->
                            PasswordVault.deleteCredential(this@SavedPasswordsActivity, item.id, profileId)
                            revealedIds.remove(item.id)
                            reloadVaultData()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                    FontManager.showStyled(builder, this@SavedPasswordsActivity, "SavedPasswordsActivity.DeleteOne")
                }
            }
            topRow.addView(domainCol)
            topRow.addView(btnDelete)
            card.addView(topRow)

            // Username row
            val userRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * density).toInt() }
            }
            val tvUser = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = item.username.ifBlank { "(No username)" }
                textSize = 13.5f
                setTextColor(if (item.username.isBlank()) secondary else primary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                FontManager.applyTextStyle(this, this@SavedPasswordsActivity, weight = 400)
            }
            val btnCopyUser = ImageButton(this).apply {
                val sz = (34 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = ContextCompat.getDrawable(
                    this@SavedPasswordsActivity,
                    resolveSelectableBorderless()
                )
                setImageResource(R.drawable.ic_copy)
                imageTintList = ColorStateList.valueOf(secondary)
                contentDescription = "Copy username"
                val pad = (7 * density).toInt()
                setPadding(pad, pad, pad, pad)
                isEnabled = item.username.isNotBlank()
                alpha = if (item.username.isNotBlank()) 1f else 0.35f
                setOnClickListener {
                    copyToClipboard("Username", item.username, sensitive = false)
                }
            }
            userRow.addView(tvUser)
            userRow.addView(btnCopyUser)
            card.addView(userRow)

            // Password row
            val passRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (4 * density).toInt() }
            }
            val tvPass = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = if (revealed) item.password else "•".repeat(item.password.length.coerceIn(8, 16))
                textSize = 13.5f
                if (revealed) {
                    typeface = Typeface.MONOSPACE
                } else {
                    FontManager.applyTextStyle(this, this@SavedPasswordsActivity, weight = 400)
                }
                setTextColor(primary)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val btnToggleReveal = ImageButton(this).apply {
                val sz = (34 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = ContextCompat.getDrawable(
                    this@SavedPasswordsActivity,
                    resolveSelectableBorderless()
                )
                setImageResource(if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
                imageTintList = ColorStateList.valueOf(accent)
                contentDescription = if (revealed) "Hide password" else "Reveal password"
                val pad = (7 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    if (item.id in revealedIds) {
                        revealedIds.remove(item.id)
                    } else {
                        revealedIds.add(item.id)
                    }
                    renderPasswordsList()
                }
            }
            val btnCopyPass = ImageButton(this).apply {
                val sz = (34 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    marginStart = (4 * density).toInt()
                }
                background = ContextCompat.getDrawable(
                    this@SavedPasswordsActivity,
                    resolveSelectableBorderless()
                )
                setImageResource(R.drawable.ic_copy)
                imageTintList = ColorStateList.valueOf(accent)
                contentDescription = "Copy password"
                val pad = (7 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    copyToClipboard("Password", item.password, sensitive = true)
                }
            }
            passRow.addView(tvPass)
            passRow.addView(btnToggleReveal)
            passRow.addView(btnCopyPass)
            card.addView(passRow)

            container.addView(card)
        }
    }

    private fun resolveSelectableBorderless(): Int {
        val outValue = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
        return outValue.resourceId
    }

    private fun copyToClipboard(label: String, value: String, sensitive: Boolean) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, value)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(this, "$label copied", Toast.LENGTH_SHORT).show()
    }

    private fun showNeverSavedSitesDialog() {
        val domains = PasswordVault.getNeverSavedDomains(this, profileId).toList()
        if (domains.isEmpty()) {
            Toast.makeText(this, "No excluded sites", Toast.LENGTH_SHORT).show()
            return
        }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Never-saved sites")
            .setItems(domains.toTypedArray()) { _, which ->
                val target = domains[which]
                PasswordVault.removeNeverSavedDomain(this, target, profileId)
                reloadVaultData()
                Toast.makeText(this, "Re-enabled save prompt for $target", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Clear All") { _, _ ->
                PasswordVault.clearNeverSavedDomains(this, profileId)
                reloadVaultData()
                Toast.makeText(this, "Cleared all excluded sites", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
        FontManager.showStyled(builder, this, "SavedPasswordsActivity.NeverSavedSites")
    }
}
