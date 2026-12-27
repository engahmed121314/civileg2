package com.civileg.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.livedata.observeAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.civileg.app.ui.compose.components.ProfessionalBottomNavBar
import com.civileg.app.ui.compose.components.ProfessionalNavigationRail
import com.civileg.app.ui.compose.screens.*
import com.civileg.app.ui.responsive.LocalWindowSize
import com.civileg.app.ui.responsive.WindowWidthClass
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.theme.CivilEngineerTheme
import com.civileg.app.ui.theme.CivilEngineerPremiumTheme
import com.civileg.app.ui.theme.ThemeMode
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.viewmodel.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

import com.civileg.app.security.AppIntegrityChecker
import com.civileg.app.support.DonationDialog
import com.civileg.app.support.DonationPromptState
import com.civileg.app.support.openSponsorsPage
import android.util.Log

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var openDrawerAction: (() -> Unit)? = null

    /**
     * Evaluated once per process, on first creation only, so rotating the device
     * does not count as an extra launch.
     */
    private var shouldPromptDonation = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    fun openDrawer() {
        openDrawerAction?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!AppIntegrityChecker.isDeviceSecure(applicationContext)) {
                    Log.w("Security", "Device security compromised - Root, Emulator or Hooking detected")
                }
            } catch (error: Exception) {
                Log.w("Security", "Device integrity check failed", error)
            }
        }

        // Apply saved language before any UI is created
        LocaleHelper.applySavedLocale(this)

        if (savedInstanceState == null) {
            shouldPromptDonation = try {
                DonationPromptState(this).registerLaunchAndCheck()
            } catch (error: Exception) {
                Log.w("Donation", "Donation prompt state unavailable", error)
                false
            }
        }

        setContent {
            val donationState = remember { DonationPromptState(this@MainActivity) }
            var showDonationPrompt by rememberSaveable { mutableStateOf(shouldPromptDonation) }

            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val projectViewModel: ProjectViewModel = hiltViewModel()
            val designs by projectViewModel.allDesigns.observeAsState(initial = emptyList())
            val designCount = designs.size

            val darkTheme = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            CivilEngineerPremiumTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                    val scope = rememberCoroutineScope()

                    LaunchedEffect(Unit) {
                        openDrawerAction = {
                            scope.launch { drawerState.open() }
                        }
                    }

                    val allProjectsList by projectViewModel.allProjects.observeAsState(initial = emptyList())
                    AppNavigation(drawerState, designCount, projectViewModel, allProjectsList)
                    com.civileg.app.trial.TrialEndedHost()

                    if (showDonationPrompt) {
                        DonationDialog(
                            onDonate = {
                                showDonationPrompt = false
                                donationState.markAnswered()
                                val opened = openSponsorsPage(this@MainActivity)
                                if (!opened) {
                                    android.widget.Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.donation_unavailable),
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onDecline = {
                                showDonationPrompt = false
                                donationState.markAnswered()
                            }
                        )
                    }
                }
            }
        }
    }

    fun setLocale(lang: String) {
        LocaleHelper.setLocale(this, lang)
        recreate()
    }
}

@Composable
fun AppNavigation(
    drawerState: DrawerState,
    designCount: Int = 0,
    projectViewModel: ProjectViewModel,
    allProjects: List<com.civileg.app.db.Project>
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    var selectedBottomTab by remember { mutableIntStateOf(0) }
    val windowSize = LocalWindowSize.current
    val useNavigationRail = windowSize.widthClass != WindowWidthClass.COMPACT

    // Map bottom nav tabs to routes
    val bottomTabRoutes = listOf("home", "design_hub", "tools_hub", "plan_2d", "more_hub")

    // Keep the selected tab in step with the destination actually shown. Writing it from inside
    // the Home composable body let Home reset it to 0 while the Design tab was opening.
    val currentBackEntry by navController.currentBackStackEntryAsState()
    val currentRouteName = currentBackEntry?.destination?.route
    LaunchedEffect(currentRouteName) {
        val tab = bottomTabRoutes.indexOf(currentRouteName)
        if (tab >= 0) selectedBottomTab = tab
        else if (currentRouteName == AppScreen.SteelDesign.route) selectedBottomTab = 2
    }

    fun navigateToTab(index: Int) {
        selectedBottomTab = index
        val route = bottomTabRoutes[index]
        if (index == 0) {
            navController.navigate(AppScreen.Home.route) {
                popUpTo(AppScreen.Home.route) { inclusive = true }
            }
        } else {
            navController.navigate(route) {
                popUpTo(AppScreen.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.nav_drawer_title), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                HorizontalDivider()
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Home, null) },
                    label = { Text(stringResource(R.string.nav_home)) },
                    selected = false,
                    onClick = { scope.launch { drawerState.close() }; navController.navigate(AppScreen.Home.route) { popUpTo(0) { inclusive = true } } }
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Folder, null) },
                    label = { Text(stringResource(R.string.nav_projects)) },
                    selected = false,
                    onClick = { scope.launch { drawerState.close() }; navController.navigate(AppScreen.Projects.route) }
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text(stringResource(R.string.nav_settings)) },
                    selected = false,
                    onClick = { scope.launch { drawerState.close() }; navController.navigate(AppScreen.Settings.route) }
                )
                NavigationDrawerItem(
                    icon = { Icon(painterResource(id = R.drawable.ic_costing), null) },
                    label = { Text(stringResource(R.string.nav_inventory)) },
                    selected = false,
                    onClick = { scope.launch { drawerState.close() }; navController.navigate(AppScreen.Inventory.route) }
                )
            }
        }
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                ProfessionalNavigationRail(
                    selectedTab = selectedBottomTab,
                    onTabSelected = { navigateToTab(it) },
                    designCount = designCount,
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        navController.navigate(AppScreen.Settings.route)
                    }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Scaffold(
                    // The keyboard covers the bottom of every page: the window is not resized for the IME, so a
                    // page's LazyColumn keeps its full height and its last items stay under the keyboard where
                    // scrolling cannot bring them out. Padding the one wrapper that holds the NavHost shrinks the
                    // content above the keyboard for every page at once, and a page that already scrolls needs no
                    // change of its own. Zero padding while the keyboard is hidden, so nothing moves otherwise.
                    modifier = Modifier.imePadding(),
                    bottomBar = {
                        if (!useNavigationRail) {
                            ProfessionalBottomNavBar(
                                selectedTab = selectedBottomTab,
                                onTabSelected = { navigateToTab(it) },
                                designCount = designCount
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = AppScreen.Home.route,
                            modifier = Modifier
                                .widthIn(max = MaterialTheme.dimens.contentMaxWidth)
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                // ═══ MAIN TABS ═══
                composable(AppScreen.Home.route) {
                    HomeScreen(
                        onNavigateTo = { route -> navController.navigate(route) },
                        onShowSettings = { navController.navigate(AppScreen.Settings.route) }
                    )
                }

                // ═══ DESIGN HUB (Tab 1) ═══
                composable("design_hub") {
                    DesignHubScreen(
                        onNavigateTo = { route -> navController.navigate(route) },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                // ═══ STEEL (Tab 2) ═══
                composable(AppScreen.SteelDesign.route) {
                    SteelDesignScreen(onNavigateBack = { navController.popBackStack() })
                }

                // ═══ TOOLS HUB (Tab 3) ═══
                composable("tools_hub") {
                    ToolsHubScreen(
                        onNavigateTo = { route -> navController.navigate(route) },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                // ═══ MORE HUB (Tab 4) ═══
                composable("more_hub") {
                    MoreHubScreen(
                        onNavigateTo = { route -> navController.navigate(route) },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                // ═══ DESIGN MODULES ═══
                composable(AppScreen.ColumnDesign.route) {
                    ColumnScreen(onNavigateBack = { navController.popBackStack() })
                }
                // The hub's biaxial card: the same page, landed on the moment inputs, so the card's label is true.
                composable(AppScreen.ColumnDesignBiaxial.route) {
                    ColumnScreen(startAtMoments = true, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.BeamDesign.route) {
                    BeamScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SlabDesign.route) {
                    SlabScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.FootingDesign.route) {
                    FootingScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToStrap = { navController.navigate(AppScreen.StrapFooting.route) },
                        onNavigateToPile = { navController.navigate(AppScreen.PileFoundation.route) },
                        onNavigateToRaft = { navController.navigate(AppScreen.RaftFoundation.route) },
                        onNavigateToStrip = { navController.navigate(AppScreen.StripFoundation.route) }
                    )
                }
                composable(AppScreen.StairDesign.route) {
                    StairScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.ColumnForProject.route) { e ->
                    ColumnScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.ColumnFromPlan.route) { e ->
                    ColumnScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        elementId = e.arguments?.getString("elementId")?.toIntOrNull() ?: -1,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.BeamFromPlan.route) { e ->
                    BeamScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planTypeId = e.arguments?.getString("typeId").orEmpty(),
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.RaftFromPlan.route) { e ->
                    RaftFoundationScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planTypeId = e.arguments?.getString("typeId").orEmpty(),
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.HordiFromPlan.route) { e ->
                    HordiSlabScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planTypeId = e.arguments?.getString("typeId").orEmpty(),
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.BeamFromElement.route) { e ->
                    BeamScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planElementId = e.arguments?.getString("elementId")?.toIntOrNull() ?: -1,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.RaftFromElement.route) { e ->
                    RaftFoundationScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planElementId = e.arguments?.getString("elementId")?.toIntOrNull() ?: -1,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.HordiFromElement.route) { e ->
                    HordiSlabScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        planElementId = e.arguments?.getString("elementId")?.toIntOrNull() ?: -1,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.BeamForProject.route) { e ->
                    BeamScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SlabForProject.route) { e ->
                    SlabScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.FootingForProject.route) { e ->
                    FootingScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToStrap = { navController.navigate(AppScreen.StrapFooting.route) },
                        onNavigateToPile = { navController.navigate(AppScreen.PileFoundation.route) },
                        onNavigateToRaft = { navController.navigate(AppScreen.RaftFoundation.route) },
                        onNavigateToStrip = { navController.navigate(AppScreen.StripFoundation.route) }
                    )
                }
                composable(AppScreen.StairForProject.route) { e ->
                    StairScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.RetainingWall.route) {
                    RetainingWallScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.TankDesign.route) {
                    TankScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SeismicAnalysis.route) {
                    SeismicScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.FrameAnalysis.route) {
                    FrameWorkspaceScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.RetainingWallForProject.route) { e ->
                    RetainingWallScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.TankForProject.route) { e ->
                    TankScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SeismicForProject.route) { e ->
                    SeismicScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.FrameAnalysisForProject.route) { e ->
                    FrameWorkspaceScreen(projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L, onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.PileFoundation.route) {
                    PileFoundationScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.RaftFoundation.route) {
                    RaftFoundationScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.StripFoundation.route) {
                    StripFoundationScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.StrapFooting.route) {
                    StrapFootingScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.WallOpening.route) {
                    WallOpeningScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SoilStructure.route) {
                    SoilStructureScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.FlatSlab.route) {
                    FlatSlabScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.WaffleSlab.route) {
                    WaffleSlabScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.HordiSlab.route) {
                    HordiSlabScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.ShearWall.route) {
                    ShearWallScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.PostTensioned.route) {
                    PostTensionedScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.AdvancedDesign.route) {
                    AdvancedDesignScreen(onNavigateBack = { navController.popBackStack() })
                }


                // ═══ QUICK TOOLS ═══
                composable(AppScreen.Calculator.route) {
                    CalculatorScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SteelTables.route) {
                    SteelTablesScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.UnitConverter.route) {
                    UnitConverterScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.BOQ.route) {
                    BOQScreen(
                        onNavigateToSummary = { id -> navController.navigate("project_summary/$id") },
                        onNavigateToExecution = { id -> navController.navigate("execution_log/$id") },
                        onNavigateToMasterBbs = { id -> navController.navigate("master_bbs/$id") },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.BOQForProject.route) { e ->
                    BOQScreen(
                        projectId = e.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                        onNavigateToSummary = { id -> navController.navigate("project_summary/$id") },
                        onNavigateToExecution = { id -> navController.navigate("execution_log/$id") },
                        onNavigateToMasterBbs = { id -> navController.navigate("master_bbs/$id") },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.WaterLevel.route) {
                    WaterLevelScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SpiritLevel.route) {
                    SpiritLevelScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Ruler.route) {
                    RulerScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.RebarSubstitution.route) {
                    RebarSubstitutionScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.ConcreteBatch.route) {
                    ConcreteBatchScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.PreDimension.route) {
                    PreDimensionScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.SlopeLevel.route) {
                    SlopeLevelScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Earthwork.route) {
                    EarthworkScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Formwork.route) {
                    FormworkScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Masonry.route) {
                    MasonryScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.PlasterPaint.route) {
                    PlasterPaintScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Plan2D.route) {
                    // The plan belongs to a project, so the tile opens a picker rather than a plan of its own.
                    Plan2DProjectPickerScreen(
                        onOpenProject = { id -> navController.navigate("plan_2d/$id") },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.Plan2DEdit.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    Plan2DScreen(
                        projectId = projectId,
                        onNavigateBack = { navController.popBackStack() },
                        onOpenSection = { navController.navigate("plan_2d_section/$projectId") },
                        onOpenColumn = { elementId ->
                            navController.navigate("project/$projectId/column/element/$elementId")
                        },
                        onOpenBeam = { typeId -> navController.navigate("project/$projectId/beam/type/$typeId") },
                        onOpenRaft = { typeId -> navController.navigate("project/$projectId/raft/type/$typeId") },
                        onOpenHordi = { typeId -> navController.navigate("project/$projectId/hordi/type/$typeId") },
                        onOpenBeamElement = { elementId -> navController.navigate("project/$projectId/beam/element/$elementId") },
                        onOpenRaftElement = { elementId -> navController.navigate("project/$projectId/raft/element/$elementId") },
                        onOpenHordiElement = { elementId -> navController.navigate("project/$projectId/hordi/element/$elementId") }
                    )
                }
                composable(AppScreen.Plan2DSection.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    Plan2DSectionScreen(
                        projectId = projectId,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.RebarTool.route) {
                    RebarToolScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.ConcreteMix.route) {
                    ConcreteMixScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.QualityEngineer.route) {
                    QualityEngineerScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.WindLoad.route) {
                    WindLoadScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.EcpWind.route) {
                    EcpWindScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.BuildingDesigner.route) {
                    BuildingDesignerScreen(onNavigateBack = { navController.popBackStack() })
                }

                // ═══ PROJECT & SETTINGS ═══
                composable(AppScreen.Projects.route) {
                    ArchiveScreen(
                        viewModel = hiltViewModel(),
                        onProjectClick = { project -> navController.navigate("project_workspace/${project.id}") },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(AppScreen.Settings.route) {
                    SettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(AppScreen.Inventory.route) {
                    InventoryScreen(onNavigateBack = { navController.popBackStack() })
                }
                
                composable(AppScreen.SiteLayout.route) {
                    SiteLayoutScreen()
                }
                
                composable(AppScreen.ProjectWorkspace.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    val project = allProjects.find { it.id == projectId }
                    val projectDesigns by remember(projectId) { projectViewModel.getDesignsForProject(projectId) }.observeAsState(initial = emptyList())
                    ProjectWorkspaceScreen(
                        projectName = project?.name ?: "",
                        projectId = projectId,
                        designs = projectDesigns,
                        onOpen = { route -> navController.navigate(route) },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(AppScreen.ProjectSite.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    val project = allProjects.find { it.id == projectId }
                    ProjectSiteScreen(
                        projectId = projectId,
                        projectName = project?.name ?: "",
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(AppScreen.StoredDesign.route) { backStackEntry ->
                    val designId = backStackEntry.arguments?.getString("designId")?.toLongOrNull() ?: 0L
                    val allStoredDesigns by projectViewModel.allDesigns.observeAsState(initial = emptyList())
                    StoredDesignScreen(
                        design = allStoredDesigns.find { it.id == designId },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(AppScreen.ProjectSummary.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    val project = allProjects.find { it.id == projectId }
                    val summaryFlow = projectViewModel.getProjectSummary(projectId).collectAsState(initial = com.civileg.app.domain.entities.ProjectSummary())
                    ProjectSummaryScreen(
                        summary = summaryFlow.value,
                        projectName = project?.name ?: "Summary",
                        projectId = projectId,
                        viewModel = projectViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable(AppScreen.ExecutionLog.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    ExecutionLogScreen(projectId = projectId, onNavigateBack = { navController.popBackStack() })
                }

                composable(AppScreen.MasterBbs.route) { backStackEntry ->
                    val projectId = backStackEntry.arguments?.getString("projectId")?.toLongOrNull() ?: 0L
                    val project = allProjects.find { it.id == projectId }
                    MasterBbsScreen(
                        projectId = projectId,
                        projectName = project?.name ?: "Master BBS",
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                        }
                    }
                }
            }
        }
    }
}