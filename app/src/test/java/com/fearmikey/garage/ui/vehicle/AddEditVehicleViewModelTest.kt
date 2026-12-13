package com.fearmikey.garage.ui.vehicle

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import com.fearmikey.garage.data.local.dao.VehicleDao
import com.fearmikey.garage.data.local.dao.VehiclePartsDao
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.dao.VehicleSpecsDao
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehiclePartsInfo
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.data.remote.VinDecoderApi
import com.fearmikey.garage.data.remote.dto.VinDecodeResponse
import com.fearmikey.garage.data.remote.dto.VinDecodeResult
import com.fearmikey.garage.data.local.entity.CustomSpec
import com.fearmikey.garage.data.repository.ImageStorageManager
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.ui.navigation.Destinations
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AddEditVehicleViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeVehicleDao : VehicleDao {
        var savedVehicle: Vehicle? = null
        val vehicleFlow = MutableStateFlow<List<Vehicle>>(
            listOf(
                Vehicle(
                    id = 1L,
                    make = "Toyota",
                    model = "Tacoma",
                    year = 2020,
                    imageUri = "img1.jpg",
                    imageOffsetY = 0.1f,
                    imageUri2 = "img2.jpg",
                    imageOffsetY2 = 0.2f,
                )
            )
        )
        override fun getAllVehicles(): Flow<List<Vehicle>> = vehicleFlow
        override fun getVehicleById(vehicleId: Long): Flow<Vehicle?> = vehicleFlow.map { list -> list.find { it.id == vehicleId } }
        override suspend fun getVehicleByIdOnce(vehicleId: Long): Vehicle? = vehicleFlow.value.find { it.id == vehicleId }
        override suspend fun upsert(vehicle: Vehicle): Long {
            savedVehicle = vehicle
            return vehicle.id
        }
        override suspend fun update(vehicle: Vehicle) { savedVehicle = vehicle }
        override suspend fun delete(vehicle: Vehicle) {}
    }

    private class FakeVehicleSpecsDao : VehicleSpecsDao {
        var savedSpecs: VehicleSpecs? = null
        val specsFlow = MutableStateFlow<VehicleSpecs?>(null)
        override fun getByVehicleId(vehicleId: Long): Flow<VehicleSpecs?> = specsFlow
        override suspend fun getByVehicleIdOnce(vehicleId: Long): VehicleSpecs? = specsFlow.value
        override suspend fun upsert(specs: VehicleSpecs) {
            savedSpecs = specs
            specsFlow.value = specs
        }
    }

    private class FakeVehiclePartsDao : VehiclePartsDao {
        override fun getByVehicleId(vehicleId: Long): Flow<VehiclePartsInfo?> = MutableStateFlow(null)
        override suspend fun upsert(info: VehiclePartsInfo) {}
    }

    private class FakeVehicleRegistrationDao : VehicleRegistrationDao {
        var savedRegistration: VehicleRegistrationInsurance? = null
        val registrationFlow = MutableStateFlow<VehicleRegistrationInsurance?>(null)
        override fun getByVehicleId(vehicleId: Long): Flow<VehicleRegistrationInsurance?> = registrationFlow
        override suspend fun upsert(registrationInsurance: VehicleRegistrationInsurance) {
            savedRegistration = registrationInsurance
            registrationFlow.value = registrationInsurance
        }
        override suspend fun deleteByVehicleId(vehicleId: Long) {
            savedRegistration = null
            registrationFlow.value = null
        }
    }

    private class FakeVinDecoderApi(
        private val results: Map<String, VinDecodeResult> = emptyMap(),
    ) : VinDecoderApi {
        override suspend fun decodeVin(vin: String, format: String): VinDecodeResponse =
            VinDecodeResponse(listOfNotNull(results[vin]))
    }

    private class FakeImageStorageManager : ImageStorageManager(ContextWrapper(null)) {
        override fun imageFile(filename: String): File = File(filename)
    }

    private class FakePreferencesRepository : PreferencesRepository {
        override val unitsType: Flow<String> = MutableStateFlow("imperial")
        override val unitSystem: Flow<UnitSystem> = MutableStateFlow(UnitSystem.IMPERIAL)
        override val currencyCode: Flow<String> = MutableStateFlow("USD")
        override val appCurrency: Flow<com.fearmikey.garage.ui.util.AppCurrency> = MutableStateFlow(com.fearmikey.garage.ui.util.AppCurrency.USD)
        override val themeType: Flow<String> = MutableStateFlow("system")
        override val onboardingCompleted: Flow<Boolean> = MutableStateFlow(true)
        override val defaultVehicleId: Flow<Long?> = MutableStateFlow(null)
        override val maintenanceMileageWindow: Flow<Int> = MutableStateFlow(500)
        override val appOpenCount: Flow<Int> = MutableStateFlow(1)
        override val buyMeACoffeeDontAskAgain: Flow<Boolean> = MutableStateFlow(false)
        override val buyMeACoffeeNextPromptOpenCount: Flow<Int> = MutableStateFlow(2)

        override suspend fun setUnitsType(units: String) {}
        override suspend fun setCurrencyCode(currencyCode: String) {}
        override suspend fun setThemeType(theme: String) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setDefaultVehicleId(vehicleId: Long?) {}
        override suspend fun setMaintenanceMileageWindow(miles: Int) {}
        override suspend fun incrementAppOpenCount(): Int = 1
        override suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {}
        override suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {}
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `editing vehicle loads existing photos up to 3`() = runTest {
        val fakeDao = FakeVehicleDao()
        val vehicleRepository = VehicleRepository(
            vehicleDao = fakeDao,
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val viewModel = AddEditVehicleViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Destinations.VEHICLE_ID_ARG to 1L)),
            vehicleRepository = vehicleRepository,
            preferencesRepository = FakePreferencesRepository(),
            imageStorageManager = FakeImageStorageManager(),
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val photos = viewModel.uiState.value.photos
        assertEquals(2, photos.size)
        assertEquals("img1.jpg", photos[0].filename)
        assertEquals(0.1f, photos[0].offsetY)
        assertEquals("img2.jpg", photos[1].filename)
        assertEquals(0.2f, photos[1].offsetY)
    }

    @Test
    fun `removing a photo updates state and save persists correct fields`() = runTest {
        val fakeDao = FakeVehicleDao()
        val vehicleRepository = VehicleRepository(
            vehicleDao = fakeDao,
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val viewModel = AddEditVehicleViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Destinations.VEHICLE_ID_ARG to 1L)),
            vehicleRepository = vehicleRepository,
            preferencesRepository = FakePreferencesRepository(),
            imageStorageManager = FakeImageStorageManager(),
        )

        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onRemovePhoto(0)

        assertEquals(1, viewModel.uiState.value.photos.size)
        assertEquals("img2.jpg", viewModel.uiState.value.photos[0].filename)

        viewModel.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = fakeDao.savedVehicle
        assertEquals("img2.jpg", saved?.imageUri)
        assertEquals(0.2f, saved?.imageOffsetY)
        assertNull(saved?.imageUri2)
        assertNull(saved?.imageUri3)
    }

    @Test
    fun `fuel type changes are saved to vehicle specs`() = runTest {
        val fakeDao = FakeVehicleDao()
        val fakeSpecsDao = FakeVehicleSpecsDao()
        val vehicleRepository = VehicleRepository(
            vehicleDao = fakeDao,
            vehicleSpecsDao = fakeSpecsDao,
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val viewModel = AddEditVehicleViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Destinations.VEHICLE_ID_ARG to 1L)),
            vehicleRepository = vehicleRepository,
            preferencesRepository = FakePreferencesRepository(),
            imageStorageManager = FakeImageStorageManager(),
        )

        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onFuelTypeChanged("Diesel")
        assertEquals("Diesel", viewModel.uiState.value.fuelType)

        viewModel.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Diesel", fakeSpecsDao.savedSpecs?.fuelType)
    }

    @Test
    fun `purchase price changes are loaded and saved to vehicle registration insurance`() = runTest {
        val fakeDao = FakeVehicleDao()
        val fakeRegDao = FakeVehicleRegistrationDao().apply {
            savedRegistration = VehicleRegistrationInsurance(vehicleId = 1L, purchasePrice = 18500.0)
            registrationFlow.value = savedRegistration
        }
        val vehicleRepository = VehicleRepository(
            vehicleDao = fakeDao,
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = fakeRegDao,
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val viewModel = AddEditVehicleViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Destinations.VEHICLE_ID_ARG to 1L)),
            vehicleRepository = vehicleRepository,
            preferencesRepository = FakePreferencesRepository(),
            imageStorageManager = FakeImageStorageManager(),
        )

        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("18500", viewModel.uiState.value.purchasePrice)

        viewModel.onPurchasePriceChanged("24999.99")
        assertEquals("24999.99", viewModel.uiState.value.purchasePrice)

        viewModel.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(24999.99, fakeRegDao.savedRegistration?.purchasePrice)
    }

    // --- VIN changes (decoded specs/trim must follow the new VIN) ---

    private val accordVin = "1HGCM82633A004352"
    private val f150Vin = "1FTFW1ET5DFC10312"

    private val accordSpecs = VehicleSpecs(
        vehicleId = 1L,
        displacementL = "2.998832712",
        engineCylinders = "6",
        fuelType = "Gasoline",
        customSpecs = listOf(CustomSpec("Tire size", "205/60R16")),
        uuid = "specs-uuid-1",
    )

    private val f150Decode = VinDecodeResult(
        modelYear = "2013",
        make = "FORD",
        model = "F-150",
        trim = "",
        displacementL = "3.5",
        engineCylinders = "6",
        fuelTypePrimary = "Gasoline",
        errorCode = "0",
    )

    private fun accordSetup(decoder: FakeVinDecoderApi = FakeVinDecoderApi(mapOf(f150Vin to f150Decode))): Triple<AddEditVehicleViewModel, FakeVehicleDao, FakeVehicleSpecsDao> {
        val dao = FakeVehicleDao().apply {
            vehicleFlow.value = listOf(Vehicle(id = 1L, vin = accordVin, year = 2003, make = "HONDA", model = "Accord", trim = "EX-V6"))
        }
        val specsDao = FakeVehicleSpecsDao().apply { specsFlow.value = accordSpecs }
        val repo = VehicleRepository(
            vehicleDao = dao,
            vehicleSpecsDao = specsDao,
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = decoder,
        )
        val vm = AddEditVehicleViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Destinations.VEHICLE_ID_ARG to 1L)),
            vehicleRepository = repo,
            preferencesRepository = FakePreferencesRepository(),
            imageStorageManager = FakeImageStorageManager(),
        )
        return Triple(vm, dao, specsDao)
    }

    @Test
    fun `changing the VIN replaces the old vehicle's specs and blank decoded trim`() = runTest {
        val (vm, dao, specsDao) = accordSetup()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("EX-V6", vm.uiState.value.trim)

        vm.onVinChanged(f150Vin)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("FORD", vm.uiState.value.make)
        assertEquals("F-150", vm.uiState.value.model)
        assertEquals("", vm.uiState.value.trim)

        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(f150Vin, dao.savedVehicle?.vin)
        assertEquals("", dao.savedVehicle?.trim)
        val saved = specsDao.savedSpecs!!
        assertEquals("3.5", saved.displacementL)
        assertEquals(1L, saved.vehicleId)
        // The user's own rows and the sync key survive the replacement.
        assertEquals(accordSpecs.customSpecs, saved.customSpecs)
        assertEquals("specs-uuid-1", saved.uuid)
    }

    @Test
    fun `clearing the VIN drops the stale decoded specs`() = runTest {
        val (vm, _, specsDao) = accordSetup()
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onVinChanged("")
        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = specsDao.savedSpecs!!
        assertNull(saved.displacementL)
        assertNull(saved.engineCylinders)
        assertEquals("Gasoline", saved.fuelType) // still the form's fuel type field
        assertEquals(accordSpecs.customSpecs, saved.customSpecs)
    }

    @Test
    fun `changing the VIN without a decode drops the stale decoded specs`() = runTest {
        // The decoder knows nothing about the new VIN, so the decode fails.
        val (vm, _, specsDao) = accordSetup(FakeVinDecoderApi())
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onVinChanged(f150Vin)
        testDispatcher.scheduler.advanceUntilIdle()
        assertNotNull(vm.uiState.value.vinDecodeError)
        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(specsDao.savedSpecs!!.displacementL)
    }

    @Test
    fun `saving with the same VIN keeps the stored specs`() = runTest {
        val (vm, _, specsDao) = accordSetup()
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onModelChanged("Accord Coupe")
        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("2.998832712", specsDao.savedSpecs?.displacementL)
        assertEquals("EX-V6", vm.uiState.value.trim)
    }

    // --- non-blocking VIN checks on save ---

    @Test
    fun `a short VIN asks before saving and saves after confirming`() = runTest {
        val (vm, dao, _) = accordSetup()
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onVinChanged("ABC123")
        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(6, vm.uiState.value.saveCheck?.nonStandardVinLength)
        assertNull(dao.savedVehicle)
        assertFalse(vm.uiState.value.saveComplete)

        vm.onSave(confirmed = true)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("ABC123", dao.savedVehicle?.vin)
        assertNull(vm.uiState.value.saveCheck)
        assertTrue(vm.uiState.value.saveComplete)
    }

    @Test
    fun `a VIN another vehicle uses asks before saving`() = runTest {
        val (vm, dao, _) = accordSetup()
        dao.vehicleFlow.value = dao.vehicleFlow.value + Vehicle(id = 2L, vin = f150Vin, year = 2013, make = "Ford", model = "F-150")
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onVinChanged(f150Vin)
        testDispatcher.scheduler.advanceUntilIdle()
        vm.onSave()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("2013 Ford F-150", vm.uiState.value.saveCheck?.duplicateVehicleName)
        assertNull(vm.uiState.value.saveCheck?.nonStandardVinLength)
        assertNull(dao.savedVehicle)

        vm.onSaveCheckDismissed()
        assertNull(vm.uiState.value.saveCheck)
    }
}
