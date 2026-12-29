package cat.temps.app.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cat.temps.app.BuildConfig
import cat.temps.app.R
import cat.temps.app.domain.model.CitySearchResult
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.UserSettings
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WeatherVisualCondition
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.radar.MapLocationPickerSheet
import cat.temps.app.ui.shaders.computeSolarElevationNormalized
import cat.temps.app.ui.shaders.weatherCardGradientColors
import cat.temps.app.ui.sheets.AppUpdateSheet
import cat.temps.app.ui.theme.TempsColors
import cat.temps.app.ui.viewmodel.AppUpdateUiState
import cat.temps.app.ui.viewmodel.WeatherUiState
import cat.temps.app.ui.viewmodel.WeatherViewModel
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.roundToInt

private val CityListBg = Color(0xFF000000)
private val CardTextShadow = Shadow(
    color = Color(0x55000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 8f,
)
private val CityCardHeight = 114.dp
private val CityCardGap = 12.dp
private val RevealDeleteWidth = 84.dp

@Composable
fun CityListScreen(
    uiState: WeatherUiState,
    viewModel: WeatherViewModel,
    onCitySelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var revealedCityId by remember { mutableStateOf<String?>(null) }
    var draggingCityId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var displayCities by remember { mutableStateOf(uiState.savedCities) }

    val listState = rememberLazyListState()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val savedIds = remember(uiState.savedCities) { uiState.savedCities.map { it.id }.toSet() }
    val regularCount = remember(uiState.savedCities) { uiState.savedCities.count { !it.isCurrentLocation } }
    val canEditList = regularCount > 0 && uiState.savedCities.size > 1
    val itemStepPx = remember(density) { with(density) { (CityCardHeight + CityCardGap).toPx() } }
    val revealWidthPx = remember(density) { with(density) { RevealDeleteWidth.toPx() } }

    LaunchedEffect(uiState.savedCities, draggingCityId) {
        if (draggingCityId == null) {
            displayCities = uiState.savedCities
        }
    }

    LaunchedEffect(canEditList) {
        if (!canEditList && isEditing) {
            isEditing = false
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) revealedCityId = null
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && revealedCityId != null) {
            revealedCityId = null
        }
    }

    BackHandler(enabled = isEditing) {
        isEditing = false
    }

    val deletedFmt = stringResource(R.string.city_deleted_snackbar)
    val undoLabel = stringResource(R.string.action_undo)

    val handleDeleteWithUndo: (SavedCity) -> Unit = { city ->
        if (!city.isCurrentLocation && displayCities.size > 1) {
            val previousOrderedIds = displayCities.filter { !it.isCurrentLocation }.map { it.id }
            revealedCityId = null
            draggingCityId = null
            dragOffsetY = 0f
            viewModel.deleteCity(city.id)
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val res = snackbarHostState.showSnackbar(
                    message = String.format(deletedFmt, city.name),
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    viewModel.restoreCity(city, previousOrderedIds)
                }
            }
        }
    }

    val latestDisplayCities by rememberUpdatedState(displayCities)
    val handleDragDelta: (String, Float) -> Unit = { cityId, deltaY ->
        dragOffsetY += deltaY
        val currentList = latestDisplayCities
        val fromIdx = currentList.indexOfFirst { it.id == cityId }
        if (fromIdx >= 0 && !currentList[fromIdx].isCurrentLocation) {
            val firstMovableIdx = if (currentList.firstOrNull()?.isCurrentLocation == true) 1 else 0
            val swapThreshold = itemStepPx * 0.55f
            if (dragOffsetY > swapThreshold && fromIdx < currentList.lastIndex) {
                val toIdx = fromIdx + 1
                val mutable = currentList.toMutableList()
                val item = mutable.removeAt(fromIdx)
                mutable.add(toIdx, item)
                displayCities = mutable
                dragOffsetY -= itemStepPx
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else if (dragOffsetY < -swapThreshold && fromIdx > firstMovableIdx) {
                val toIdx = fromIdx - 1
                val mutable = currentList.toMutableList()
                val item = mutable.removeAt(fromIdx)
                mutable.add(toIdx, item)
                displayCities = mutable
                dragOffsetY += itemStepPx
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    val handleDragFinish: () -> Unit = {
        val orderedIds = latestDisplayCities.filter { !it.isCurrentLocation }.map { it.id }
        draggingCityId = null
        dragOffsetY = 0f
        viewModel.reorderCities(orderedIds)
    }

    val foregroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onBackgroundLocationPermissionResult(granted)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CityListBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header: "Temps" + sleek glass "Tria al mapa" (or "Fet" when editing) + circular `···` menu button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.cities_header_temps),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = TempsColors.TextPrimary,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isEditing) {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { isEditing = false }
                                .padding(horizontal = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.cities_done),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TempsColors.TextPrimary,
                                maxLines = 1,
                            )
                        }
                    } else {
                        // Sleek glass "Tria al mapa" button opening the interactive pin-drop picker
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.11f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                .clickable {
                                    focusManager.clearFocus()
                                    revealedCityId = null
                                    viewModel.openMapPicker()
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddLocationAlt,
                                contentDescription = stringResource(R.string.cities_pick_on_map),
                                tint = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(R.string.cities_pick_on_map),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = TempsColors.TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    Box {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.11f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                .clickable(role = Role.Button) { menuExpanded = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = stringResource(R.string.menu_more),
                                tint = TempsColors.TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        SettingsOverflowMenu(
                            expanded = menuExpanded,
                            settings = uiState.settings,
                            canEditList = canEditList,
                            isEditing = isEditing,
                            hasLocationPermission = uiState.hasLocationPermission,
                            hasBackgroundLocationPermission = uiState.hasBackgroundLocationPermission,
                            onDismiss = { menuExpanded = false },
                            onToggleEditList = {
                                menuExpanded = false
                                revealedCityId = null
                                focusManager.clearFocus()
                                isEditing = !isEditing
                            },
                            onSelectWindUnit = { unit ->
                                viewModel.setWindUnit(unit)
                                menuExpanded = false
                            },
                            onToggleXema = { enabled ->
                                viewModel.setXemaOverrideEnabled(enabled)
                            },
                            onRequestForegroundLocation = {
                                menuExpanded = false
                                foregroundLocationLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ),
                                )
                            },
                            onRequestBackgroundLocation = {
                                menuExpanded = false
                                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            },
                            onCheckForUpdates = {
                                menuExpanded = false
                                viewModel.checkForAppUpdate()
                            },
                        )
                    }
                }
            }

            // Apple-style rounded Search Bar
            AppleSearchBar(
                query = uiState.searchQuery,
                onQueryChange = {
                    if (isEditing && it.isNotBlank()) isEditing = false
                    revealedCityId = null
                    viewModel.onSearchQueryChanged(it)
                },
                onClear = {
                    viewModel.clearSearch()
                    focusManager.clearFocus()
                },
                onDone = { focusManager.clearFocus() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )

            if (isEditing) {
                Text(
                    text = stringResource(R.string.cities_reorder_hint),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = Color.White.copy(alpha = 0.56f),
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 2.dp),
                )
            }

            Spacer(modifier = Modifier.height(if (isEditing) 8.dp else 14.dp))

            if (uiState.searchQuery.isNotBlank()) {
                LiveSearchResultsList(
                    query = uiState.searchQuery,
                    results = uiState.searchResults,
                    savedIds = savedIds,
                    isSearching = uiState.isSearching,
                    hasError = uiState.searchError,
                    onRetry = viewModel::retrySearch,
                    onResultClick = { result ->
                        focusManager.clearFocus()
                        viewModel.addCityAndSelect(result) {
                            onCitySelected()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = draggingCityId == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 2.dp,
                        bottom = 72.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(CityCardGap),
                ) {
                    items(
                        items = displayCities,
                        key = { it.id },
                    ) { city ->
                        val bundle = uiState.weatherByCityId[city.id]
                        val canDelete = !city.isCurrentLocation && displayCities.size > 1
                        val canReorder = !city.isCurrentLocation && regularCount > 1
                        val isDraggingThis = draggingCityId == city.id
                        val isRevealed = revealedCityId == city.id

                        val itemAnimModifier = if (isDraggingThis) {
                            Modifier
                                .zIndex(10f)
                                .graphicsLayer {
                                    translationY = dragOffsetY
                                    scaleX = 1.025f
                                    scaleY = 1.025f
                                    shadowElevation = 18f
                                }
                        } else {
                            Modifier.animateItem()
                        }

                        CityListRow(
                            city = city,
                            bundle = bundle,
                            isEditing = isEditing,
                            canDelete = canDelete,
                            canReorder = canReorder,
                            isDraggingThis = isDraggingThis,
                            isRevealed = isRevealed,
                            revealWidthPx = revealWidthPx,
                            onToggleReveal = { reveal ->
                                revealedCityId = if (reveal) city.id else null
                            },
                            onOpenCity = {
                                if (revealedCityId != null) {
                                    revealedCityId = null
                                } else if (!isEditing) {
                                    viewModel.selectCity(city.id)
                                    onCitySelected()
                                }
                            },
                            onDeleteClick = { handleDeleteWithUndo(city) },
                            onStartDrag = {
                                revealedCityId = null
                                dragOffsetY = 0f
                                draggingCityId = city.id
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragDeltaY = { dy -> handleDragDelta(city.id, dy) },
                            onDragEnd = handleDragFinish,
                            modifier = itemAnimModifier,
                        )
                    }

                    item(key = "attribution_city_list") {
                        Text(
                            text = stringResource(R.string.settings_data_sources),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = Color.White.copy(alpha = 0.42f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, start = 4.dp, end = 4.dp),
                        )
                    }
                }
            }
        }

        // Elegant dark undo Snackbar at the bottom
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) { data ->
            Snackbar(
                shape = RoundedCornerShape(14.dp),
                containerColor = Color(0xFF242426),
                contentColor = TempsColors.TextPrimary,
                action = data.visuals.actionLabel?.let { label ->
                    {
                        TextButton(onClick = { data.performAction() }) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TempsColors.AccentCyan,
                            )
                        }
                    }
                },
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    if (uiState.showMapPicker) {
        val anchorCity = uiState.savedCities.getOrNull(uiState.activeCityIndex)
            ?: uiState.savedCities.firstOrNull()
        MapLocationPickerSheet(
            initialLatitude = anchorCity?.latitude ?: 41.3874,
            initialLongitude = anchorCity?.longitude ?: 2.1686,
            onInspectPin = { lat, lon -> viewModel.inspectMapPin(lat, lon) },
            onConfirmCity = { savedCity ->
                viewModel.dismissMapPicker()
                viewModel.addCustomCity(savedCity) {
                    onCitySelected()
                }
            },
            onDismiss = viewModel::dismissMapPicker,
        )
    }

    if (uiState.appUpdateState !is AppUpdateUiState.Hidden) {
        AppUpdateSheet(
            state = uiState.appUpdateState,
            onDismiss = viewModel::dismissAppUpdate,
            onRecheck = viewModel::checkForAppUpdate,
            onDownload = viewModel::downloadAppUpdate,
            onCancelDownload = viewModel::cancelAppUpdateDownload,
            onRefreshPermission = viewModel::refreshInstallPermissionState,
            buildPermissionIntent = viewModel::buildInstallPermissionIntent,
            onLaunchInstaller = { apkFile ->
                viewModel.buildInstallApkIntent(apkFile)?.let { intent ->
                    runCatching { context.startActivity(intent) }
                }
            },
        )
    }
}

@Composable
private fun CityListRow(
    city: SavedCity,
    bundle: WeatherBundle?,
    isEditing: Boolean,
    canDelete: Boolean,
    canReorder: Boolean,
    isDraggingThis: Boolean,
    isRevealed: Boolean,
    revealWidthPx: Float,
    onToggleReveal: (Boolean) -> Unit,
    onOpenCity: () -> Unit,
    onDeleteClick: () -> Unit,
    onStartDrag: () -> Unit,
    onDragDeltaY: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestIsEditing by rememberUpdatedState(isEditing)
    val latestCanDelete by rememberUpdatedState(canDelete)
    val latestCanReorder by rememberUpdatedState(canReorder)
    val latestIsRevealed by rememberUpdatedState(isRevealed)
    val latestOnStartDrag by rememberUpdatedState(onStartDrag)
    val latestOnDragDeltaY by rememberUpdatedState(onDragDeltaY)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnToggleReveal by rememberUpdatedState(onToggleReveal)

    var localSwipePx by remember(city.id) { mutableFloatStateOf(0f) }
    var isSwiping by remember(city.id) { mutableStateOf(false) }

    val targetOffsetPx = when {
        isEditing || isDraggingThis || !canDelete -> 0f
        isSwiping -> localSwipePx
        isRevealed -> -revealWidthPx
        else -> 0f
    }
    val animatedOffsetPx by animateFloatAsState(
        targetValue = targetOffsetPx,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
        label = "city_swipe_offset_${city.id}",
    )

    val longPressReorderModifier = if (!isEditing && canReorder && !isRevealed) {
        Modifier.pointerInput(city.id, isEditing, isRevealed, canReorder) {
            detectDragGesturesAfterLongPress(
                onDragStart = { latestOnStartDrag() },
                onDrag = { change, dragAmount ->
                    change.consume()
                    latestOnDragDeltaY(dragAmount.y)
                },
                onDragEnd = { latestOnDragEnd() },
                onDragCancel = { latestOnDragEnd() },
            )
        }
    } else {
        Modifier
    }

    val swipeRevealModifier = if (!isEditing && canDelete && !isDraggingThis) {
        Modifier.pointerInput(city.id, isEditing, canDelete, revealWidthPx) {
            detectHorizontalDragGestures(
                onDragStart = {
                    isSwiping = true
                    localSwipePx = if (latestIsRevealed) -revealWidthPx else 0f
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (!latestIsEditing && latestCanDelete) {
                        change.consume()
                        localSwipePx = (localSwipePx + dragAmount).coerceIn(-revealWidthPx, 0f)
                    }
                },
                onDragEnd = {
                    val shouldReveal = localSwipePx < -revealWidthPx * 0.42f
                    isSwiping = false
                    latestOnToggleReveal(shouldReveal)
                },
                onDragCancel = {
                    isSwiping = false
                    latestOnToggleReveal(false)
                },
            )
        }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(longPressReorderModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isEditing && canDelete) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(TempsColors.AccentRed)
                    .clickable(onClick = onDeleteClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.city_delete),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp)),
        ) {
            // Safe reveal action behind card (ONLY deletes on explicit button tap)
            if (!isEditing && canDelete && animatedOffsetPx < -1f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(TempsColors.AccentRed.copy(alpha = 0.94f))
                        .clickable(onClick = onDeleteClick),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Column(
                        modifier = Modifier.width(RevealDeleteWidth),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.city_delete),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.city_delete),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color.White,
                        )
                    }
                }
            }

            CityAtmosphericCard(
                city = city,
                bundle = bundle,
                onClick = onOpenCity,
                modifier = Modifier
                    .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                    .then(
                        if (isDraggingThis) {
                            Modifier.border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.38f),
                                shape = RoundedCornerShape(20.dp),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .then(swipeRevealModifier),
            )
        }

        if (isEditing && canReorder) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(width = 32.dp, height = 56.dp)
                    .pointerInput(city.id, canReorder) {
                        detectDragGestures(
                            onDragStart = {
                                if (latestCanReorder) latestOnStartDrag()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestOnDragDeltaY(dragAmount.y)
                            },
                            onDragEnd = { latestOnDragEnd() },
                            onDragCancel = { latestOnDragEnd() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.cities_reorder_hint),
                    tint = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsOverflowMenu(
    expanded: Boolean,
    settings: UserSettings,
    canEditList: Boolean,
    isEditing: Boolean,
    hasLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    onDismiss: () -> Unit,
    onToggleEditList: () -> Unit,
    onSelectWindUnit: (WindUnit) -> Unit,
    onToggleXema: (Boolean) -> Unit,
    onRequestForegroundLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onCheckForUpdates: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.width(260.dp),
    ) {
        if (canEditList) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(
                            if (isEditing) R.string.cities_done else R.string.cities_edit_list,
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = onToggleEditList,
            )
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        Text(
            text = stringResource(R.string.settings_wind_unit).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
            ),
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        WindUnit.entries.forEach { unit ->
            val selected = settings.windUnit == unit
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(WmoWeatherMapper.windUnitLabelRes(unit)),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) TempsColors.AccentCyan else TempsColors.TextPrimary,
                    )
                },
                trailingIcon = {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = TempsColors.AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                onClick = { onSelectWindUnit(unit) },
            )
        }

        HorizontalDivider(
            color = Color.White.copy(alpha = 0.14f),
            modifier = Modifier.padding(vertical = 4.dp),
        )

        // XEMA Catalonia Sensor Override Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleXema(!settings.xemaOverrideEnabled) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = stringResource(R.string.cities_xema_toggle_short),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_xema_override_desc),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    ),
                    color = TempsColors.TextSecondary,
                )
            }
            Switch(
                checked = settings.xemaOverrideEnabled,
                onCheckedChange = onToggleXema,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = TempsColors.AccentGreen,
                    uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                    uncheckedTrackColor = Color.White.copy(alpha = 0.18f),
                ),
            )
        }

        if (!hasLocationPermission || !hasBackgroundLocationPermission) {
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.padding(vertical = 4.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!hasLocationPermission) {
                            onRequestForegroundLocation()
                        } else {
                            onRequestBackgroundLocation()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = stringResource(
                            if (!hasLocationPermission) {
                                R.string.settings_location_enable_title
                            } else {
                                R.string.settings_bg_location_title
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = TempsColors.AccentCyan,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            if (!hasLocationPermission) {
                                R.string.settings_location_enable_desc
                            } else {
                                R.string.settings_bg_location_desc
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        ),
                        color = TempsColors.TextSecondary,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.NearMe,
                    contentDescription = null,
                    tint = TempsColors.AccentCyan,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        HorizontalDivider(
            color = Color.White.copy(alpha = 0.14f),
            modifier = Modifier.padding(vertical = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onCheckForUpdates)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = stringResource(R.string.settings_check_updates),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_current_version_format, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextSecondary,
                )
            }
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = TempsColors.AccentCyan,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun AppleSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.58f),
            modifier = Modifier.size(19.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_city_placeholder),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = Color.White.copy(alpha = 0.48f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    color = TempsColors.TextPrimary,
                ),
                cursorBrush = SolidColor(TempsColors.AccentCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onDone() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cities_clear_search),
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveSearchResultsList(
    query: String,
    results: List<CitySearchResult>,
    savedIds: Set<String>,
    isSearching: Boolean,
    hasError: Boolean,
    onRetry: () -> Unit,
    onResultClick: (CitySearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isSearching -> {
            Box(
                modifier = modifier,
                contentAlignment = Alignment.TopCenter,
            ) {
                Row(
                    modifier = Modifier.padding(top = 36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = TempsColors.AccentCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.cities_searching),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TempsColors.TextSecondary,
                    )
                }
            }
        }

        hasError -> {
            Column(
                modifier = modifier.padding(top = 36.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.search_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TempsColors.TextSecondary,
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(TempsColors.AccentCyan.copy(alpha = 0.2f))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = TempsColors.AccentCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_retry),
                        style = MaterialTheme.typography.labelLarge,
                        color = TempsColors.TextPrimary,
                    )
                }
            }
        }

        results.isEmpty() && query.trim().length >= 2 -> {
            Box(
                modifier = modifier.padding(top = 36.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = stringResource(R.string.search_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TempsColors.TextSecondary,
                )
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                items(
                    items = results,
                    key = { "${it.id}_${it.latitude}_${it.longitude}" },
                ) { item ->
                    val alreadySaved = item.id in savedIds
                    val subtitle = listOfNotNull(
                        item.admin1?.takeIf { it.isNotBlank() },
                        item.country.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onResultClick(item) }
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TempsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = TempsColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (alreadySaved) Color.White.copy(alpha = 0.10f)
                                    else TempsColors.AccentCyan.copy(alpha = 0.22f)
                                )
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (alreadySaved) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (alreadySaved) TempsColors.AccentGreen else TempsColors.AccentCyan,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    if (alreadySaved) R.string.city_added else R.string.city_add
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TempsColors.TextPrimary,
                            )
                        }
                    }
                    GlassDivider()
                }
            }
        }
    }
}

@Composable
private fun CityAtmosphericCard(
    city: SavedCity,
    bundle: WeatherBundle?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visualCondition = remember(bundle) {
        if (bundle != null) {
            WmoWeatherMapper.visualConditionFor(
                wmoCode = bundle.current.conditionWmoCode,
                isDay = bundle.current.isDay,
            )
        } else {
            WeatherVisualCondition.CLEAR_NIGHT
        }
    }

    val solarElevation = remember(bundle) {
        if (bundle != null) {
            computeSolarElevationNormalized(
                nowEpochSeconds = Instant.now().epochSecond,
                sunriseEpochSeconds = bundle.current.sunriseEpochSeconds,
                sunsetEpochSeconds = bundle.current.sunsetEpochSeconds,
            )
        } else {
            -0.45f
        }
    }

    val gradientColors = remember(visualCondition, solarElevation) {
        weatherCardGradientColors(visualCondition, solarElevation)
    }

    val localTime = WeatherFormatting.formatCurrentCityTime(city.timezone)
    val today = bundle?.daily?.firstOrNull()
    val conditionText = bundle?.let {
        stringResource(WmoWeatherMapper.descriptionResFor(it.current.conditionWmoCode))
    } ?: stringResource(R.string.loading_weather)

    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(114.dp)
            .clip(shape)
            .background(Brush.verticalGradient(colors = gradientColors))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
            .clickable(onClick = onClick),
    ) {
        // Lightweight miniature atmospheric texture layer (stars at night, subtle clouds/sun glow)
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (visualCondition) {
                WeatherVisualCondition.CLEAR_NIGHT,
                WeatherVisualCondition.PARTLY_CLOUDY_NIGHT -> {
                    val starCoords = listOf(
                        0.12f to 0.24f, 0.28f to 0.16f, 0.44f to 0.30f,
                        0.63f to 0.18f, 0.77f to 0.32f, 0.88f to 0.15f,
                        0.52f to 0.12f, 0.36f to 0.42f,
                    )
                    starCoords.forEachIndexed { idx, (fx, fy) ->
                        drawCircle(
                            color = Color.White.copy(alpha = if (idx % 2 == 0) 0.45f else 0.25f),
                            radius = if (idx % 3 == 0) 1.6.dp.toPx() else 1.dp.toPx(),
                            center = Offset(size.width * fx, size.height * fy),
                        )
                    }
                }
                WeatherVisualCondition.CLEAR_DAY -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0x66FFF4CC),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.86f, size.height * 0.18f),
                            radius = size.height * 1.1f,
                        ),
                        center = Offset(size.width * 0.86f, size.height * 0.18f),
                        radius = size.height * 1.1f,
                    )
                }
                else -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.32f, size.height * 0.22f),
                            radius = size.width * 0.48f,
                        ),
                        center = Offset(size.width * 0.32f, size.height * 0.22f),
                        radius = size.width * 0.48f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.72f, size.height * 0.35f),
                            radius = size.width * 0.42f,
                        ),
                        center = Offset(size.width * 0.72f, size.height * 0.35f),
                        radius = size.width * 0.42f,
                    )
                }
            }
        }

        // Subtle legibility scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x14000000),
                            Color(0x36000000),
                        )
                    )
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left: City title, local time / XEMA badge, bottom condition
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (city.isCurrentLocation) {
                            Icon(
                                imageVector = Icons.Rounded.NearMe,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = if (city.isCurrentLocation) {
                                stringResource(R.string.my_location)
                            } else {
                                city.name
                            },
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                shadow = CardTextShadow,
                            ),
                            color = TempsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (city.isCurrentLocation) {
                                "${city.name} · $localTime"
                            } else {
                                localTime
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                                shadow = CardTextShadow,
                            ),
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (bundle?.xemaTelemetry?.isActiveOverride == true) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                            ) {
                                Text(
                                    text = "XEMA",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.3.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.90f),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    text = conditionText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = CardTextShadow,
                    ),
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Right: Large light temperature + bottom Màx / Mín
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = bundle?.let { "${it.current.temperature.roundToInt()}°" } ?: "–°",
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontSize = 48.sp,
                        lineHeight = 50.sp,
                        fontWeight = FontWeight.Light,
                        fontFeatureSettings = "tnum",
                        shadow = CardTextShadow,
                    ),
                    color = TempsColors.TextPrimary,
                )

                Spacer(modifier = Modifier.weight(1f))

                if (today != null) {
                    Text(
                        text = stringResource(
                            R.string.high_low_format,
                            today.tempMax.roundToInt(),
                            today.tempMin.roundToInt(),
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                            shadow = CardTextShadow,
                        ),
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }
    }
}
