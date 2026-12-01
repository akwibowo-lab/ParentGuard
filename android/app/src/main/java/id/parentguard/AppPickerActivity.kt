package id.parentguard

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Layar pemilih aplikasi untuk dikunci (dipakai bersama oleh mode asli & decoy).
 * Mengambil daftar aplikasi launcher via PackageManager + <queries> tanpa QUERY_ALL_PACKAGES.
 */
class AppPickerActivity : AppCompatActivity() {

    data class AppEntry(
        val label: String,
        val packageName: String,
        val initial: String
    )

    private lateinit var controller: PolicyController
    private lateinit var rvApps: RecyclerView
    private lateinit var tvEmptySearch: TextView
    private lateinit var chipAll: TextView
    private lateinit var chipLocked: TextView
    private lateinit var btnApplyLock: MaterialButton
    private lateinit var adapter: AppPickerAdapter

    private val allApps = mutableListOf<AppEntry>()
    private val selectedLocked = mutableSetOf<String>()
    private var initialLocked = emptySet<String>()
    private var showLockedOnly = false
    private var searchQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AuthSession.applyRecentsAndScreenshotProtection(this)
        AuthSession.registerScreenOffReceiver(this)
        setContentView(R.layout.activity_app_picker)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        val isDecoy = intent.getBooleanExtra(DashboardActivity.EXTRA_IS_DECOY, false)
        controller = if (isDecoy) DecoyPolicyController(this) else RealPolicyController(this)

        if (!AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)) {
            return
        }

        initialLocked = controller.getLockedPackages()
        selectedLocked.addAll(initialLocked)

        rvApps = findViewById(R.id.rvApps)
        tvEmptySearch = findViewById(R.id.tvEmptySearch)
        chipAll = findViewById(R.id.chipAll)
        chipLocked = findViewById(R.id.chipLocked)
        btnApplyLock = findViewById(R.id.btnApplyLock)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            AuthSession.beginInternalNavigation()
            finish()
        }

        loadLauncherApps()

        adapter = AppPickerAdapter(
            isLocked = { pkg -> selectedLocked.contains(pkg) },
            onToggle = { pkg, locked ->
                if (locked) selectedLocked.add(pkg) else selectedLocked.remove(pkg)
                updateCounters()
                if (showLockedOnly) {
                    applyFilter()
                }
            }
        )

        rvApps.layoutManager = LinearLayoutManager(this)
        rvApps.adapter = adapter

        findViewById<EditText>(R.id.etSearchApps).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                searchQuery = s?.toString()?.trim()?.lowercase().orEmpty()
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        chipAll.setOnClickListener {
            showLockedOnly = false
            updateFilterChips()
            applyFilter()
        }

        chipLocked.setOnClickListener {
            showLockedOnly = true
            updateFilterChips()
            applyFilter()
        }

        btnApplyLock.setOnClickListener {
            applyChangesAndClose()
        }

        updateFilterChips()
        updateCounters()
        applyFilter()
    }

    private fun loadLauncherApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = HashSet<String>()
        val list = mutableListOf<AppEntry>()

        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == packageName || !seen.add(pkg)) continue
            val label = info.loadLabel(pm).toString().trim().ifEmpty { pkg }
            val initial = label.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            list.add(AppEntry(label = label, packageName = pkg, initial = initial))
        }

        // Sertakan paket yang sudah terkunci sebelumnya meski tidak muncul di launcher
        for (pkg in initialLocked) {
            if (seen.add(pkg)) {
                val initial = pkg.substringAfterLast('.').firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                list.add(AppEntry(label = pkg, packageName = pkg, initial = initial))
            }
        }

        list.sortBy { it.label.lowercase() }
        allApps.clear()
        allApps.addAll(list)
    }

    private fun applyFilter() {
        val filtered = allApps.filter { entry ->
            val matchesTab = !showLockedOnly || selectedLocked.contains(entry.packageName)
            val matchesQuery = searchQuery.isEmpty() ||
                entry.label.lowercase().contains(searchQuery) ||
                entry.packageName.lowercase().contains(searchQuery)
            matchesTab && matchesQuery
        }
        adapter.submitList(filtered)
        tvEmptySearch.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun updateFilterChips() {
        val ink = ContextCompat.getColor(this, R.color.pg_ink)
        val bg = ContextCompat.getColor(this, R.color.pg_bg)
        val surface = ContextCompat.getColor(this, R.color.pg_surface)
        val muted = ContextCompat.getColor(this, R.color.pg_muted)
        val line = ContextCompat.getColor(this, R.color.pg_line)
        val radius = 999f * resources.displayMetrics.density
        val strokePx = resources.displayMetrics.density.toInt().coerceAtLeast(1)

        fun styleChip(view: TextView, selected: Boolean) {
            val drawable = GradientDrawable().apply {
                cornerRadius = radius
                if (selected) {
                    setColor(ink)
                } else {
                    setColor(surface)
                    setStroke(strokePx, line)
                }
            }
            view.background = drawable
            view.setTextColor(if (selected) bg else muted)
        }

        styleChip(chipAll, !showLockedOnly)
        styleChip(chipLocked, showLockedOnly)
    }

    private fun updateCounters() {
        val count = selectedLocked.size
        chipLocked.text = getString(R.string.picker_filter_locked, count)
        btnApplyLock.text = getString(R.string.picker_btn_apply, count)
    }

    private fun applyChangesAndClose() {
        val toLock = selectedLocked - initialLocked
        val toUnlock = initialLocked - selectedLocked

        val limitedToBlock = toLock.mapNotNull { pkg ->
            val min = controller.getActiveTimeLimitMinutes(pkg)
            if (min != null) pkg to min else null
        }

        if (limitedToBlock.isNotEmpty()) {
            val summary = limitedToBlock.joinToString("\n") { (pkg, min) ->
                val label = allApps.firstOrNull { it.packageName == pkg }?.label ?: pkg
                "• $label (batas $min mnt/hari)"
            }
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Konfirmasi Blokir Aplikasi")
                .setMessage(
                    "Aplikasi berikut punya batas waktu aktif:\n\n$summary\n\n" +
                        "Memblokir akan menonaktifkan batas sementara dan memulihkannya saat blokir dibuka. Lanjutkan?"
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Ya, Blokir") { _, _ ->
                    commitLockChanges(toLock, toUnlock)
                }
                .show()
            return
        }

        commitLockChanges(toLock, toUnlock)
    }

    private fun commitLockChanges(toLock: Set<String>, toUnlock: Set<String>) {
        for (pkg in toLock) {
            controller.setAppLocked(pkg, true)
        }
        for (pkg in toUnlock) {
            controller.setAppLocked(pkg, false)
        }

        Toast.makeText(this, R.string.picker_toast_applied, Toast.LENGTH_SHORT).show()
        AuthSession.beginInternalNavigation()
        finish()
    }

    override fun onStart() {
        super.onStart()
        val isDecoy = intent.getBooleanExtra(DashboardActivity.EXTRA_IS_DECOY, false)
        AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)
    }

    override fun onResume() {
        super.onResume()
        val isDecoy = intent.getBooleanExtra(DashboardActivity.EXTRA_IS_DECOY, false)
        AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        AuthSession.touch()
    }

    override fun onStop() {
        super.onStop()
        AuthSession.onSensitiveActivityStop(this)
    }

    private class AppPickerAdapter(
        private val isLocked: (String) -> Boolean,
        private val onToggle: (String, Boolean) -> Unit
    ) : RecyclerView.Adapter<AppPickerAdapter.ViewHolder>() {

        private var items: List<AppEntry> = emptyList()

        fun submitList(list: List<AppEntry>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_picker_app, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.tvInitial.text = item.initial
            holder.tvName.text = item.label
            holder.tvPackage.text = item.packageName
            holder.divider.visibility = if (position == items.lastIndex) View.GONE else View.VISIBLE

            holder.switchLock.setOnCheckedChangeListener(null)
            holder.switchLock.isChecked = isLocked(item.packageName)
            holder.switchLock.setOnCheckedChangeListener { _, checked ->
                onToggle(item.packageName, checked)
            }
            holder.itemView.setOnClickListener {
                holder.switchLock.toggle()
            }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvInitial: TextView = view.findViewById(R.id.tvAppInitial)
            val tvName: TextView = view.findViewById(R.id.tvAppName)
            val tvPackage: TextView = view.findViewById(R.id.tvAppPackage)
            val switchLock: MaterialSwitch = view.findViewById(R.id.switchLockApp)
            val divider: View = view.findViewById(R.id.dividerItem)
        }
    }

    companion object {
        fun createIntent(context: Context, isDecoy: Boolean): Intent {
            return Intent(context, AppPickerActivity::class.java).apply {
                putExtra(DashboardActivity.EXTRA_IS_DECOY, isDecoy)
            }
        }
    }
}
