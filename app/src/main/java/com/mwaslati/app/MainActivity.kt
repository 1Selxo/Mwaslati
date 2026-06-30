package com.mwaslati.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.Filter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray

class MainActivity : Activity(), LocationListener {
    private val allRoutes = mutableListOf<RouteLine>()
    private lateinit var adapter: RouteAdapter
    private lateinit var webView: WebView
    private lateinit var browsePanel: LinearLayout
    private lateinit var planPanel: LinearLayout
    private lateinit var browseButton: Button
    private lateinit var planButton: Button
    private lateinit var searchInput: EditText
    private lateinit var fromInput: AutoCompleteTextView
    private lateinit var toInput: AutoCompleteTextView
    private lateinit var resultsLabel: TextView
    private lateinit var mapStatus: TextView
    private lateinit var mapFrame: LinearLayout
    private lateinit var routeSearch: RouteSearch.SearchIndex
    private lateinit var placeIndex: RouteSearch.PlaceIndex
    private val searchHandler = Handler(Looper.getMainLooper())
    private var browseSearchRunnable: Runnable? = null
    private var planSearchRunnable: Runnable? = null
    private var mapReady = false
    private var pendingRoute: RouteLine? = null
    private lateinit var stationsJson: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        adapter = RouteAdapter(this)
        loadRoutes()
        setContentView(buildScreen())
        configureMap()
        showBrowse()
        showResults(allRoutes)
    }

    private fun loadRoutes() {
        val json = assets.open("routes.json").bufferedReader().use { it.readText() }
        val array = JSONArray(json)
        repeat(array.length()) { allRoutes += RouteLine.fromJson(array.getJSONObject(it)) }
        routeSearch = RouteSearch.SearchIndex(allRoutes)
        placeIndex = RouteSearch.PlaceIndex(allRoutes)
        stationsJson = assets.open("stations.json").bufferedReader().use { it.readText() }
    }

    private fun buildScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(248, 246, 240))
        }
        root.addView(buildHeader())
        root.addView(buildTabs())

        browsePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(8))
            searchInput = input("ابحث برقم الخط أو المنطقة")
            addView(searchInput)
            searchInput.addTextChangedListener(SimpleTextWatcher {
                scheduleBrowseSearch(it)
                updateSearchMode()
            })
            searchInput.setOnFocusChangeListener { _, _ -> updateSearchMode() }
        }
        root.addView(browsePanel)

        planPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            fromInput = planInput("أنا موجود في...")
            toInput = planInput("أريد الذهاب إلى...")
            addView(fromInput)
            addView(toInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })
            val actions = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val locate = actionButton("استخدم موقعي", false).apply { setOnClickListener { requestCurrentLocation() } }
            val recommend = actionButton("اقترح الخطوط", true).apply {
                setOnClickListener {
                    val matches = routeSearch.recommend(fromInput.text.toString(), toInput.text.toString())
                    showResults(matches)
                    if (matches.isEmpty()) Toast.makeText(this@MainActivity, "جرّب اسم منطقة أو محطة أقرب", Toast.LENGTH_SHORT).show()
                }
            }
            actions.addView(locate, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6); topMargin = dp(8) })
            actions.addView(recommend, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6); topMargin = dp(8) })
            addView(actions)
        }
        root.addView(planPanel)

        mapFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            webView = WebView(this@MainActivity)
            mapStatus = TextView(this@MainActivity).apply {
                text = "اختر خطاً لعرضه على الخريطة"
                textSize = 12f
                setTextColor(Color.rgb(73, 89, 96))
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }
            addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(mapStatus, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(27)))
        }
        root.addView(mapFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.92f))

        resultsLabel = TextView(this).apply {
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(23, 42, 58))
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
        }
        root.addView(resultsLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)))

        val list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            clipToPadding = false
            setPadding(0, 0, 0, dp(8))
            setOnItemClickListener { _, _, position, _ ->
                searchInput.clearFocus()
                if (::mapFrame.isInitialized) mapFrame.visibility = View.VISIBLE
                selectRoute(this@MainActivity.adapter.getItem(position))
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.08f))
        return root
    }

    private fun buildHeader() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(14), dp(20), dp(12))
        setBackgroundColor(Color.rgb(8, 127, 115))
        addView(TextView(this@MainActivity).apply {
            text = "مواصلاتي"
            textSize = 26f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.END
        })
        addView(TextView(this@MainActivity).apply {
            text = "خطك من هنا لحد هناك"
            textSize = 13f
            setTextColor(Color.rgb(214, 242, 237))
            gravity = Gravity.END
        })
    }

    private fun buildTabs() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(14), dp(10), dp(14), 0)
        browseButton = actionButton("تصفح الخطوط", true).apply { setOnClickListener { showBrowse() } }
        planButton = actionButton("خطط رحلتك", false).apply { setOnClickListener { showPlan() } }
        addView(planButton, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) })
        addView(browseButton, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(5) })
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun configureMap() {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.userAgentString += " Mwaslati/1.0 (Android; contact: local-app)"
        webView.addJavascriptInterface(MapBridge(), "Mwaslati")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                mapReady = true
                webView.evaluateJavascript("setStations($stationsJson)", null)
                pendingRoute?.also { selectRoute(it) }
                pendingRoute = null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                if (uri.host?.contains("google") == true || uri.host?.contains("goo.gl") == true) {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                    return true
                }
                return false
            }
        }
        webView.loadUrl("file:///android_asset/map.html")
    }

    private fun selectRoute(route: RouteLine) {
        pendingRoute = route
        mapStatus.text = "جاري رسم خط ${route.number}..."
        if (mapReady) webView.evaluateJavascript("showRoute(${route.toJson()})", null)
    }

    private fun showBrowse() {
        if (!::browsePanel.isInitialized) return
        browsePanel.visibility = View.VISIBLE
        planPanel.visibility = View.GONE
        styleTab(browseButton, true)
        styleTab(planButton, false)
        showResults(routeSearch.browse(searchInput.text.toString()))
        updateSearchMode()
    }

    private fun showPlan() {
        browsePanel.visibility = View.GONE
        planPanel.visibility = View.VISIBLE
        styleTab(browseButton, false)
        styleTab(planButton, true)
        if (::mapFrame.isInitialized) mapFrame.visibility = View.VISIBLE
    }

    private fun showResults(routes: List<RouteLine>) {
        adapter.submit(routes)
        resultsLabel.text = if (routes.isEmpty()) "لا توجد نتائج" else "${routes.size} خط"
    }

    private fun scheduleBrowseSearch(query: String) {
        browseSearchRunnable?.let { searchHandler.removeCallbacks(it) }
        val delay = if (query.isBlank()) 0L else 120L
        browseSearchRunnable = Runnable { showResults(routeSearch.browse(query)) }
        searchHandler.postDelayed(browseSearchRunnable!!, delay)
    }

    private fun schedulePlanRecommendations() {
        planSearchRunnable?.let { searchHandler.removeCallbacks(it) }
        planSearchRunnable = Runnable { refreshPlanRecommendations() }
        searchHandler.postDelayed(planSearchRunnable!!, 140L)
    }

    private fun updateSearchMode() {
        if (!::mapFrame.isInitialized || !::browsePanel.isInitialized || browsePanel.visibility != View.VISIBLE) return
        val query = searchInput.text?.toString().orEmpty()
        mapFrame.visibility = if (searchInput.hasFocus() || query.isNotBlank()) View.GONE else View.VISIBLE
    }

    private fun refreshPlanRecommendations() {
        if (!::fromInput.isInitialized || !::toInput.isInitialized) return
        val from = fromInput.text.toString()
        val to = toInput.text.toString()
        if (from.isNotBlank() && to.isNotBlank()) {
            showResults(routeSearch.recommend(from, to))
        }
    }

    private fun input(hintText: String) = EditText(this).apply {
        hint = hintText
        textSize = 15f
        setSingleLine(true)
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(dp(16), 0, dp(16), 0)
        background = rounded(Color.WHITE, Color.rgb(219, 225, 222), 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
    }

    private fun planInput(hintText: String) = AutoCompleteTextView(this).apply {
        val suggestionsAdapter = PlaceSuggestionAdapter(this@MainActivity)
        setAdapter(suggestionsAdapter)
        threshold = 1
        hint = hintText
        textSize = 15f
        setSingleLine(true)
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(dp(16), 0, dp(16), 0)
        background = rounded(Color.WHITE, Color.rgb(219, 225, 222), 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        addTextChangedListener(SimpleTextWatcher { query ->
            val suggestions = placeIndex.suggest(query)
            suggestionsAdapter.submit(suggestions)
            if (hasFocus() && query.isNotBlank() && suggestions.isNotEmpty()) post { showDropDown() }
            schedulePlanRecommendations()
        })
        setOnFocusChangeListener { _, hasFocus ->
            val query = text?.toString().orEmpty()
            if (hasFocus && query.isNotBlank()) {
                val suggestions = placeIndex.suggest(query)
                suggestionsAdapter.submit(suggestions)
                if (suggestions.isNotEmpty()) post { showDropDown() }
            }
        }
    }

    private fun actionButton(label: String, filled: Boolean) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        styleTab(this, filled)
    }

    private fun styleTab(button: Button, selected: Boolean) {
        button.setTextColor(if (selected) Color.WHITE else Color.rgb(8, 127, 115))
        button.background = rounded(if (selected) Color.rgb(8, 127, 115) else Color.WHITE, Color.rgb(8, 127, 115), 13)
    }

    private fun rounded(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun requestCurrentLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
            return
        }
        startLocationLookup()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationLookup() {
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        if (provider == null) {
            Toast.makeText(this, "فعّل الموقع من الإعدادات", Toast.LENGTH_SHORT).show()
            startActivity(android.content.Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        fromInput.setText("جاري تحديد موقعك...")
        manager.getLastKnownLocation(provider)?.let { onLocationChanged(it) }
        manager.requestSingleUpdate(provider, this, mainLooper)
    }

    override fun onLocationChanged(location: Location) {
        if (!mapReady) return
        val js = "showUserLocation(${location.latitude},${location.longitude})"
        webView.evaluateJavascript(js, null)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_LOCATION && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startLocationLookup()
    }

    inner class MapBridge {
        @JavascriptInterface fun onMapStatus(message: String) = runOnUiThread { mapStatus.text = message }
        @JavascriptInterface fun onReverseGeocoded(label: String) = runOnUiThread { fromInput.setText(label) }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object { private const val REQUEST_LOCATION = 42 }
}

private class SimpleTextWatcher(private val onChange: (String) -> Unit) : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChange(s?.toString().orEmpty())
    override fun afterTextChanged(s: android.text.Editable?) = Unit
}

private class PlaceSuggestionAdapter(context: Context) :
    ArrayAdapter<String>(context, android.R.layout.simple_dropdown_item_1line, mutableListOf()) {
    private val currentSuggestions = mutableListOf<String>()

    fun submit(items: List<String>) {
        currentSuggestions.clear()
        currentSuggestions.addAll(items)
        clear()
        addAll(currentSuggestions)
        notifyDataSetChanged()
    }

    override fun getFilter(): Filter = object : Filter() {
        override fun performFiltering(constraint: CharSequence?) = FilterResults().apply {
            values = currentSuggestions.toList()
            count = currentSuggestions.size
        }

        @Suppress("UNCHECKED_CAST")
        override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
            clear()
            addAll(results?.values as? List<String> ?: emptyList())
            notifyDataSetChanged()
        }
    }
}
