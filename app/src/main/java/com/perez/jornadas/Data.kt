package com.perez.jornadas

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Entity(tableName = "person")
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dailyPay: Double = 0.0,       // lo que te pagan por día
    val dailyExpenses: Double = 0.0,  // (sin uso)
    val weekdayPays: String = ""      // pago por día de la semana, lun..dom separados por coma; vacío = pago base
)

/** Pagos por día de la semana (lunes=0 ... domingo=6). null = usa el pago base. */
fun Person.weekdayRates(): List<Double?> {
    val parts = weekdayPays.split(",")
    return (0..6).map { parts.getOrNull(it)?.trim()?.toDoubleOrNull() }
}
/** Pago que le toca a esta persona en una fecha: el del día de la semana si lo hay, si no el base. */
fun Person.payFor(date: LocalDate): Double = weekdayRates()[date.dayOfWeek.value - 1] ?: dailyPay

@Entity(
    tableName = "workday",
    indices = [Index(value = ["personId", "date"], unique = true)],
    foreignKeys = [ForeignKey(
        entity = Person::class, parentColumns = ["id"],
        childColumns = ["personId"], onDelete = ForeignKey.CASCADE
    )]
)
data class Workday(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val date: Long,            // LocalDate.toEpochDay()
    val pay: Double,           // monto del día (PRECIO)
    val expenses: Double,      // (sin uso: los viáticos están en la tabla expense)
    val note: String = ""
)

/** Un viático de una persona en un día, con su concepto (Colectivo, Uber, Remis...). Puede haber varios por día. */
@Entity(
    tableName = "expense",
    indices = [Index(value = ["personId"]), Index(value = ["date"])],
    foreignKeys = [ForeignKey(
        entity = Person::class, parentColumns = ["id"],
        childColumns = ["personId"], onDelete = ForeignKey.CASCADE
    )]
)
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val date: Long,
    val concept: String,
    val amount: Double
)

/** Tipo de viático con su monto habitual (se carga solo al agregarlo a un día). */
@Entity(tableName = "expense_concept")
data class ExpenseConcept(@PrimaryKey val name: String, val defaultAmount: Double = 0.0)

/** Lugar de trabajo (por ejemplo "Escuela Norte" u "Oficina"). */
@Entity(tableName = "place")
data class Place(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

/** Cuánto cobra una persona en un lugar: por hora (mode = "hour") o fijo por turno (mode = "day"). */
@Entity(
    tableName = "person_place",
    primaryKeys = ["personId", "placeId"],
    indices = [Index(value = ["placeId"])],
    foreignKeys = [
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Place::class, parentColumns = ["id"], childColumns = ["placeId"], onDelete = ForeignKey.CASCADE)
    ]
)
data class PersonPlace(val personId: Long, val placeId: Long, val mode: String = "hour", val rate: Double = 0.0)

/** Un turno de una persona en un día: lugar y horario (cualquiera puede faltar) con su pago. Puede haber varios por día. */
@Entity(
    tableName = "shift",
    indices = [Index(value = ["personId", "date"]), Index(value = ["placeId"])],
    foreignKeys = [
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Place::class, parentColumns = ["id"], childColumns = ["placeId"], onDelete = ForeignKey.SET_NULL)
    ]
)
data class Shift(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val date: Long,
    val placeId: Long? = null,
    val startMin: Int? = null,   // minutos desde las 00:00
    val endMin: Int? = null,
    val pay: Double = 0.0
)

/** Horas de un turno (si termina "antes" de lo que empezó, cruzó la medianoche). */
fun shiftHours(start: Int?, end: Int?): Double =
    if (start == null || end == null) 0.0 else (if (end >= start) end - start else end + 1440 - start) / 60.0

/** Día con pago especial (por ejemplo Navidad ×2). year = 0 significa "todos los años". */
@Entity(tableName = "special_day")
data class SpecialDay(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val month: Int,
    val day: Int,
    val year: Int = 0,
    val multiplier: Double = 2.0
)
/** Aviso que se muestra abajo; si undoable, trae el botón "Deshacer". */
data class Notice(val text: String, val undoable: Boolean)

fun SpecialDay.matches(d: LocalDate): Boolean = d.monthValue == month && d.dayOfMonth == day && (year == 0 || d.year == year)

@Dao
interface AppDao {
    @Query("SELECT * FROM person ORDER BY name") fun persons(): Flow<List<Person>>
    @Query("SELECT COUNT(*) FROM person") suspend fun personCount(): Int
    @Insert suspend fun insertPerson(p: Person): Long
    @Update suspend fun updatePerson(p: Person)
    @Delete suspend fun deletePerson(p: Person)

    @Query("SELECT * FROM workday WHERE date BETWEEN :from AND :to")
    fun workdays(from: Long, to: Long): Flow<List<Workday>>
    @Query("SELECT * FROM workday ORDER BY date") fun allWorkdays(): Flow<List<Workday>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertWorkday(w: Workday)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertWorkdays(list: List<Workday>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertWorkdays(list: List<Workday>)
    @Query("SELECT * FROM workday WHERE personId = :pid") suspend fun workdaysOfPerson(pid: Long): List<Workday>
    @Query("SELECT * FROM workday WHERE date IN (:dates)") suspend fun workdaysOn(dates: List<Long>): List<Workday>
    @Query("DELETE FROM workday WHERE date IN (:dates)") suspend fun deleteWorkdaysOn(dates: List<Long>)
    @Query("DELETE FROM workday WHERE personId = :pid AND date = :date") suspend fun deleteWorkday(pid: Long, date: Long)

    @Query("SELECT * FROM expense WHERE date BETWEEN :from AND :to") fun expenses(from: Long, to: Long): Flow<List<Expense>>
    @Query("SELECT * FROM expense") fun allExpenses(): Flow<List<Expense>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertExpense(e: Expense)
    @Insert suspend fun insertExpenses(list: List<Expense>)
    @Delete suspend fun deleteExpense(e: Expense)
    @Query("SELECT * FROM expense WHERE date IN (:dates)") suspend fun expensesOn(dates: List<Long>): List<Expense>
    @Query("SELECT * FROM expense WHERE personId = :pid AND date IN (:dates)") suspend fun expensesOf(pid: Long, dates: List<Long>): List<Expense>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertExpenses(list: List<Expense>)
    @Query("DELETE FROM expense WHERE date IN (:dates)") suspend fun deleteExpensesOn(dates: List<Long>)
    @Query("DELETE FROM expense WHERE personId = :pid AND date IN (:dates)") suspend fun deleteExpensesOf(pid: Long, dates: List<Long>)
    @Query("DELETE FROM expense WHERE personId = :pid AND date = :date") suspend fun deleteExpensesOfDay(pid: Long, date: Long)

    @Query("SELECT * FROM expense_concept ORDER BY name") fun concepts(): Flow<List<ExpenseConcept>>
    @Query("SELECT COUNT(*) FROM expense_concept") suspend fun conceptCount(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertConcept(c: ExpenseConcept)
    @Delete suspend fun deleteConcept(c: ExpenseConcept)

    @Query("SELECT * FROM place ORDER BY name") fun places(): Flow<List<Place>>
    @Insert suspend fun insertPlace(p: Place): Long
    @Delete suspend fun deletePlace(p: Place)
    @Query("SELECT * FROM person_place") fun personPlaces(): Flow<List<PersonPlace>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertPersonPlace(pp: PersonPlace)
    @Query("DELETE FROM person_place WHERE personId = :pid AND placeId = :placeId") suspend fun deletePersonPlace(pid: Long, placeId: Long)

    @Query("SELECT * FROM shift WHERE date BETWEEN :from AND :to") fun shifts(from: Long, to: Long): Flow<List<Shift>>
    @Query("SELECT * FROM shift") fun allShifts(): Flow<List<Shift>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertShift(s: Shift)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertShifts(list: List<Shift>)
    @Delete suspend fun deleteShift(s: Shift)
    @Query("SELECT * FROM shift WHERE date IN (:dates)") suspend fun shiftsOn(dates: List<Long>): List<Shift>
    @Query("SELECT * FROM shift WHERE personId = :pid AND date IN (:dates)") suspend fun shiftsOf(pid: Long, dates: List<Long>): List<Shift>
    @Query("SELECT * FROM shift WHERE personId = :pid") suspend fun shiftsOfPerson(pid: Long): List<Shift>
    @Query("DELETE FROM shift WHERE date IN (:dates)") suspend fun deleteShiftsOn(dates: List<Long>)
    @Query("DELETE FROM shift WHERE personId = :pid AND date = :date") suspend fun deleteShiftsOfDay(pid: Long, date: Long)
    @Query("DELETE FROM shift WHERE personId = :pid AND date IN (:dates)") suspend fun deleteShiftsOf(pid: Long, dates: List<Long>)

    @Query("SELECT * FROM special_day ORDER BY month, day") fun specialDays(): Flow<List<SpecialDay>>
    @Insert suspend fun insertSpecial(s: SpecialDay): Long
    @Update suspend fun updateSpecial(s: SpecialDay)
    @Delete suspend fun deleteSpecial(s: SpecialDay)
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS day_expense (date INTEGER NOT NULL, amount REAL NOT NULL, PRIMARY KEY(date))")
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE person ADD COLUMN weekdayPays TEXT NOT NULL DEFAULT ''")
    }
}

private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS special_day (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, month INTEGER NOT NULL, day INTEGER NOT NULL, year INTEGER NOT NULL, multiplier REAL NOT NULL)")
    }
}

/** Viáticos por persona y día con concepto. El viático "total por día repartido" de las versiones anteriores se descarta. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS day_expense")
        db.execSQL("CREATE TABLE IF NOT EXISTS expense (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, personId INTEGER NOT NULL, date INTEGER NOT NULL, concept TEXT NOT NULL, amount REAL NOT NULL, FOREIGN KEY(personId) REFERENCES person(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_personId ON expense (personId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_date ON expense (date)")
        db.execSQL("CREATE TABLE IF NOT EXISTS expense_concept (name TEXT NOT NULL, defaultAmount REAL NOT NULL, PRIMARY KEY(name))")
    }
}

/** Lugares de trabajo, tarifas por lugar y turnos con horario. */
private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS place (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS person_place (personId INTEGER NOT NULL, placeId INTEGER NOT NULL, mode TEXT NOT NULL, rate REAL NOT NULL, PRIMARY KEY(personId, placeId), FOREIGN KEY(personId) REFERENCES person(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(placeId) REFERENCES place(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_person_place_placeId ON person_place (placeId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS shift (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, personId INTEGER NOT NULL, date INTEGER NOT NULL, placeId INTEGER, startMin INTEGER, endMin INTEGER, pay REAL NOT NULL, FOREIGN KEY(personId) REFERENCES person(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(placeId) REFERENCES place(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shift_personId_date ON shift (personId, date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_shift_placeId ON shift (placeId)")
    }
}

@Database(entities = [Person::class, Workday::class, Expense::class, ExpenseConcept::class, SpecialDay::class, Place::class, PersonPlace::class, Shift::class], version = 6, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "jornadas.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { inst = it }
        }
    }
}

private fun titleCase(s: String) =
    s.trim().split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

/** Lee una fecha de una celda: número de Excel, o texto tipo 28/2/2025 o 2/28/2025. */
private fun readDate(sh: SheetData, r: Int, c: Int): Long? {
    sh.num(r, c)?.let { return it.toLong() - 25569 }
    val txt = sh[r, c]?.trim() ?: return null
    val p = txt.split("/", "-", ".")
    if (p.size != 3) return null
    val a = p[0].trim().toIntOrNull() ?: return null
    val b = p[1].trim().toIntOrNull() ?: return null
    var y = p[2].trim().toIntOrNull() ?: return null
    if (y < 100) y += 2000
    val (d, m) = if (a > 12) a to b else if (b > 12) b to a else a to b
    return try { LocalDate.of(y, m, d).toEpochDay() } catch (e: Exception) { null }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainVM(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    val month = MutableStateFlow(YearMonth.now())   // siempre arranca en el mes actual

    // ----- Apariencia (se guarda en el celu) -----
    val paletteId = MutableStateFlow(prefs.getString("palette", "atardecer") ?: "atardecer")
    val themeMode = MutableStateFlow(prefs.getString("themeMode", "auto") ?: "auto")
    fun setPalette(id: String) { paletteId.value = id; prefs.edit().putString("palette", id).apply() }
    fun setThemeMode(mode: String) { themeMode.value = mode; prefs.edit().putString("themeMode", mode).apply() }
    val persons = dao.persons().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val workdays = month.flatMapLatest { m ->
        dao.workdays(m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allWorkdays = dao.allWorkdays().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ----- Avisos y Deshacer: lo último que se hizo se puede revertir desde el aviso -----
    private val noticeFlow = MutableSharedFlow<Notice>(extraBufferCapacity = 4)
    val notices: SharedFlow<Notice> = noticeFlow.asSharedFlow()
    private var undoAction: (suspend () -> Unit)? = null
    private fun offerUndo(message: String, action: suspend () -> Unit) {
        undoAction = action
        noticeFlow.tryEmit(Notice(message, true))
    }
    private fun info(message: String) { noticeFlow.tryEmit(Notice(message, false)) }
    fun undo() = viewModelScope.launch {
        val a = undoAction
        undoAction = null
        a?.invoke()
    }

    // ----- Viáticos por persona y día, con concepto -----
    val expenses = month.flatMapLatest { m ->
        dao.expenses(m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allExpenses = dao.allExpenses().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val concepts = dao.concepts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ----- Lugares de trabajo, tarifas por lugar y turnos con horario -----
    val places = dao.places().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val personPlaces = dao.personPlaces().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val shifts = month.flatMapLatest { m ->
        dao.shifts(m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allShifts = dao.allShifts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addPlace(name: String) = viewModelScope.launch {
        val n = name.trim()
        if (n.isNotEmpty() && places.value.none { it.name.equals(n, ignoreCase = true) }) dao.insertPlace(Place(name = n))
    }
    fun deletePlace(pl: Place) = viewModelScope.launch { dao.deletePlace(pl) }
    fun setPersonPlace(personId: Long, placeId: Long, mode: String, rate: Double) = viewModelScope.launch {
        dao.upsertPersonPlace(PersonPlace(personId, placeId, mode, rate))
    }
    fun removePersonPlace(personId: Long, placeId: Long) = viewModelScope.launch { dao.deletePersonPlace(personId, placeId) }

    /**
     * Pago de un turno según la tarifa de esa persona en ese lugar (por hora x horas, o fijo por turno),
     * multiplicado por el día especial si lo hay. Sin lugar o sin tarifa vale 0.
     */
    fun shiftPayFor(p: Person, placeId: Long?, d: LocalDate, start: Int?, end: Int?, mult: Double? = null): Double {
        val pp = if (placeId == null) null else personPlaces.value.firstOrNull { it.personId == p.id && it.placeId == placeId }
        val m = mult ?: (specials.value.firstOrNull { it.matches(d) }?.multiplier ?: 1.0)
        val base = when {
            pp == null -> 0.0
            pp.mode == "hour" -> pp.rate * shiftHours(start, end)
            else -> pp.rate
        }
        return base * m
    }

    /** El pago del día pasa a ser la suma de los turnos (si los turnos tienen pago). */
    private suspend fun syncDayPay(personId: Long, date: Long) {
        val sh = dao.shiftsOf(personId, listOf(date))
        val w = dao.workdaysOn(listOf(date)).firstOrNull { it.personId == personId } ?: return
        val sum = sh.sumOf { it.pay }
        if (sh.isNotEmpty() && sum > 0.0 && sum != w.pay) dao.upsertWorkday(w.copy(pay = sum))
    }

    /** Recalcula el pago de un día: con turnos, la suma de sus turnos; sin turnos, la tarifa del día. */
    private suspend fun repriceWorkday(w: Workday, p: Person, mult: Double? = null): Workday {
        val d = LocalDate.ofEpochDay(w.date)
        val m = mult ?: (specials.value.firstOrNull { it.matches(d) }?.multiplier ?: 1.0)
        val sh = dao.shiftsOf(p.id, listOf(w.date))
        if (sh.isNotEmpty()) {
            val upd = sh.map { it.copy(pay = shiftPayFor(p, it.placeId, d, it.startMin, it.endMin, m)) }
            dao.upsertShifts(upd)
            val sum = upd.sumOf { it.pay }
            if (sum > 0.0) return w.copy(pay = sum)
        }
        return w.copy(pay = p.payFor(d) * m)
    }

    fun addShift(personId: Long, date: Long, placeId: Long?) = viewModelScope.launch {
        val p = persons.value.firstOrNull { it.id == personId } ?: return@launch
        val pay = shiftPayFor(p, placeId, LocalDate.ofEpochDay(date), null, null)
        dao.upsertShift(Shift(personId = personId, date = date, placeId = placeId, pay = pay))
        syncDayPay(personId, date)
    }

    /** recompute = true vuelve a calcular el pago con la tarifa del lugar y las horas; false respeta el pago escrito a mano. */
    fun updateShift(s: Shift, recompute: Boolean) = viewModelScope.launch {
        val p = persons.value.firstOrNull { it.id == s.personId } ?: return@launch
        val hasRate = s.placeId != null && personPlaces.value.any { it.personId == s.personId && it.placeId == s.placeId }
        val fixed = if (recompute && hasRate) s.copy(pay = shiftPayFor(p, s.placeId, LocalDate.ofEpochDay(s.date), s.startMin, s.endMin)) else s
        dao.upsertShift(fixed)
        syncDayPay(s.personId, s.date)
    }

    fun deleteShift(s: Shift) = viewModelScope.launch {
        dao.deleteShift(s)
        syncDayPay(s.personId, s.date)
        offerUndo("Turno quitado") { dao.upsertShift(s); syncDayPay(s.personId, s.date) }
    }

    /** Recalcula los turnos ya cargados de una persona con sus tarifas actuales. */
    fun repriceShiftsOf(p: Person) = viewModelScope.launch {
        val dates = dao.shiftsOfPerson(p.id).map { it.date }.toSet()
        val ws = dao.workdaysOfPerson(p.id).filter { it.date in dates }.map { repriceWorkday(it, p) }
        if (ws.isNotEmpty()) dao.upsertWorkdays(ws)
        info(if (ws.isEmpty()) "No hay turnos cargados para recalcular" else "Se recalcularon ${ws.size} días con turnos")
    }

    /** Agrega un viático. Si el concepto es nuevo, lo suma a la lista de tipos de viático. */
    fun addExpense(personId: Long, date: Long, concept: String, amount: Double) = viewModelScope.launch {
        val name = concept.trim()
        if (name.isEmpty()) return@launch
        val known = concepts.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (known == null) dao.upsertConcept(ExpenseConcept(name, 0.0))
        dao.upsertExpense(Expense(personId = personId, date = date, concept = known?.name ?: name, amount = amount))
    }
    fun saveExpense(e: Expense) = viewModelScope.launch { dao.upsertExpense(e) }
    fun deleteExpense(e: Expense) = viewModelScope.launch {
        dao.deleteExpense(e)
        offerUndo("Viático quitado") { dao.upsertExpenses(listOf(e)) }
    }
    fun saveConcept(c: ExpenseConcept) = viewModelScope.launch {
        if (c.name.isNotBlank()) dao.upsertConcept(c.copy(name = c.name.trim()))
    }
    fun deleteConcept(c: ExpenseConcept) = viewModelScope.launch { dao.deleteConcept(c) }

    // ----- Días especiales (pago multiplicado) -----
    val specials = dao.specialDays().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Pago de una persona en una fecha: tarifa del día de la semana por el multiplicador del día especial (si lo hay). */
    fun payOf(p: Person, d: LocalDate): Double = p.payFor(d) * (specials.value.firstOrNull { it.matches(d) }?.multiplier ?: 1.0)

    fun saveSpecial(sd: SpecialDay, applyToExisting: Boolean) = viewModelScope.launch {
        val id = if (sd.id == 0L) dao.insertSpecial(sd) else { dao.updateSpecial(sd); sd.id }
        if (applyToExisting) {
            val saved = sd.copy(id = id)
            val byId = persons.value.associateBy { it.id }
            val list = allWorkdays.value.filter { saved.matches(LocalDate.ofEpochDay(it.date)) }.mapNotNull { w ->
                byId[w.personId]?.let { p -> repriceWorkday(w, p, saved.multiplier) }
            }
            if (list.isNotEmpty()) dao.upsertWorkdays(list)
        }
    }

    fun deleteSpecial(sd: SpecialDay) = viewModelScope.launch { dao.deleteSpecial(sd) }

    // ----- Exportar -----
    /** Arma el .xlsx. month = null exporta todo el historial; personId = null exporta a todas las personas. */
    fun buildExport(month: YearMonth?, personId: Long?): ByteArray {
        val ps = if (personId == null) persons.value else persons.value.filter { it.id == personId }
        val ids = ps.map { it.id }.toSet()
        val from = month?.atDay(1)?.toEpochDay() ?: Long.MIN_VALUE
        val to = month?.atEndOfMonth()?.toEpochDay() ?: Long.MAX_VALUE
        val ws = allWorkdays.value.filter { it.personId in ids && it.date in from..to }
        val ex = allExpenses.value.filter { it.personId in ids && it.date in from..to }
        val sh = allShifts.value.filter { it.personId in ids && it.date in from..to }
        return XlsxExporter.build(
            ps, ws, ex, concepts.value, specials.value,
            sh, places.value, personPlaces.value.filter { it.personId in ids }, multi = ps.size > 1
        )
    }

    // ----- Importar una planilla exportada por la app (o con el mismo formato) -----
    fun importXlsx(bytes: ByteArray, onDone: (String) -> Unit) = viewModelScope.launch {
        val msg = try { doImport(bytes) } catch (e: Exception) {
            "No pude leer el archivo. ¿Es una planilla Excel con el formato de la app?"
        }
        onDone(msg)
    }

    private suspend fun doImport(bytes: ByteArray): String {
        val wb = XlsxReader.read(bytes)
        val reserved = setOf("Personas", "Especiales", "Conceptos", "Lugares", "TarifasLugar", "Turnos")
        val existing = persons.value.toMutableList()
        fun key(s: String) = s.trim().lowercase()
        var newPersons = 0
        var newSpecials = 0

        suspend fun personNamed(name: String): Person {
            val found = existing.firstOrNull { key(it.name) == key(name) }
            if (found != null) return found
            val p = Person(name = name.trim())
            val np = p.copy(id = dao.insertPerson(p))
            existing.add(np)
            newPersons++
            return np
        }

        // Personas y tarifas
        wb["Personas"]?.let { sh ->
            for (r in 2..sh.maxRow) {
                val name = sh[r, 0] ?: continue
                val base = sh.num(r, 1) ?: 0.0
                val wp = (0..6).joinToString(",") { sh.num(r, 2 + it)?.toString() ?: "" }
                val cur = existing.firstOrNull { key(it.name) == key(name) }
                if (cur == null) {
                    val p = Person(name = name.trim(), dailyPay = base, weekdayPays = wp)
                    existing.add(p.copy(id = dao.insertPerson(p)))
                    newPersons++
                } else {
                    val upd = cur.copy(dailyPay = base, weekdayPays = wp)
                    dao.updatePerson(upd)
                    existing[existing.indexOf(cur)] = upd
                }
            }
        }
        // Tipos de viático
        val knownConcepts = concepts.value.associateBy { key(it.name) }.toMutableMap()
        wb["Conceptos"]?.let { sh ->
            for (r in 2..sh.maxRow) {
                val nm = sh[r, 0] ?: continue
                val c = ExpenseConcept(knownConcepts[key(nm)]?.name ?: nm.trim(), sh.num(r, 1) ?: 0.0)
                dao.upsertConcept(c)
                knownConcepts[key(nm)] = c
            }
        }
        // Lugares de trabajo y tarifas por lugar
        val placeByKey = places.value.associateBy { key(it.name) }.toMutableMap()
        suspend fun placeNamed(name: String): Place {
            placeByKey[key(name)]?.let { return it }
            val np = Place(name = name.trim()).let { it.copy(id = dao.insertPlace(it)) }
            placeByKey[key(name)] = np
            return np
        }
        wb["Lugares"]?.let { sh ->
            for (r in 2..sh.maxRow) { val nm = sh[r, 0] ?: continue; placeNamed(nm) }
        }
        wb["TarifasLugar"]?.let { sh ->
            for (r in 2..sh.maxRow) {
                val pn = sh[r, 0] ?: continue
                val ln = sh[r, 1] ?: continue
                val person = personNamed(pn)
                val place = placeNamed(ln)
                val m = sh[r, 2]?.lowercase() ?: ""
                val mode = if (m.contains("día") || m.contains("dia") || m.contains("day")) "day" else "hour"
                dao.upsertPersonPlace(PersonPlace(person.id, place.id, mode, sh.num(r, 3) ?: 0.0))
            }
        }
        // Días especiales
        wb["Especiales"]?.let { sh ->
            val cur = specials.value
            for (r in 2..sh.maxRow) {
                val mo = sh.num(r, 1)?.toInt() ?: continue
                val d = sh.num(r, 2)?.toInt() ?: continue
                if (mo !in 1..12 || d !in 1..31) continue
                val y = sh.num(r, 3)?.toInt() ?: 0
                val m = sh.num(r, 4)?.takeIf { it > 0.0 } ?: 2.0
                val label = sh[r, 0] ?: "Día especial"
                val same = cur.firstOrNull { it.month == mo && it.day == d && it.year == y }
                if (same == null) { dao.insertSpecial(SpecialDay(label = label, month = mo, day = d, year = y, multiplier = m)); newSpecials++ }
                else dao.updateSpecial(same.copy(label = label, multiplier = m))
            }
        }

        // Hojas de meses: DÍA | PRECIO | (un viático por columna) | TOTAL | NOTA ... PERSONA
        val work = ArrayList<Workday>()
        val exps = ArrayList<Expense>()
        for ((name, sh) in wb) {
            if (name in reserved) continue
            val a = sh[1, 0]?.trim()?.uppercase()
            if ((a == "DÍA" || a == "DIA") && sh[1, 2]?.trim()?.uppercase() == "PRECIO") {
                val cols = ArrayList<Pair<Int, String>>()
                var totalCol = -1
                for (c in 3..40) {
                    val h = sh[1, c]?.trim() ?: continue
                    if (h.uppercase() == "TOTAL") { totalCol = c; break }
                    cols.add(c to h)
                }
                var noteCol = -1
                var personName: String? = null
                for (c in 0..60) {
                    val h = sh[1, c]?.trim() ?: continue
                    if (totalCol >= 0 && c == totalCol + 1 && h.uppercase() == "NOTA") noteCol = c
                    if (h.uppercase() == "PERSONA") personName = sh[1, c + 1]?.trim()
                }
                // Si el archivo no dice de quién es (por ejemplo una planilla armada a mano): la única persona que haya, o "Importado"
                val person = personNamed(personName ?: if (existing.size == 1) existing[0].name else "Importado")
                for (r in 2..sh.maxRow) {
                    val date = readDate(sh, r, 1) ?: continue
                    val note = if (noteCol >= 0) sh[r, noteCol] ?: "" else ""
                    work.add(Workday(personId = person.id, date = date, pay = sh.num(r, 2) ?: 0.0, expenses = 0.0, note = note))
                    for ((c, h) in cols) {
                        val v = sh.num(r, c) ?: continue
                        if (v == 0.0) continue
                        val known = knownConcepts[key(h)]
                        val cname = known?.name ?: titleCase(h)
                        if (known == null) {
                            val nc = ExpenseConcept(cname, 0.0)
                            dao.upsertConcept(nc)
                            knownConcepts[key(h)] = nc
                        }
                        exps.add(Expense(personId = person.id, date = date, concept = cname, amount = v))
                    }
                }
            } else if (a == "FECHA") {
                // Formato de versiones anteriores: solo se importan los días con su pago
                val person = personNamed(name)
                for (r in 2..sh.maxRow) {
                    val serial = sh.num(r, 0) ?: break
                    work.add(Workday(personId = person.id, date = serial.toLong() - 25569, pay = sh.num(r, 3) ?: 0.0, expenses = 0.0, note = sh[r, 2] ?: ""))
                }
            }
        }
        // Turnos (hoja oculta): se reemplazan los de esas personas y fechas
        val shiftsIn = ArrayList<Shift>()
        wb["Turnos"]?.let { sh ->
            for (r in 2..sh.maxRow) {
                val pn = sh[r, 0] ?: continue
                val date = readDate(sh, r, 1) ?: continue
                val person = personNamed(pn)
                val place = sh[r, 2]?.let { placeNamed(it) }
                shiftsIn.add(
                    Shift(
                        personId = person.id, date = date, placeId = place?.id,
                        startMin = sh.num(r, 3)?.toInt(), endMin = sh.num(r, 4)?.toInt(), pay = sh.num(r, 5) ?: 0.0
                    )
                )
            }
        }
        if (work.isEmpty() && newPersons == 0 && newSpecials == 0) return "No encontré días en el archivo."
        if (work.isNotEmpty()) {
            dao.upsertWorkdays(work)
            // Los viáticos de esas personas y fechas se reemplazan por los del archivo (así importar dos veces no duplica)
            for ((pid, list) in work.groupBy { it.personId }) {
                list.map { it.date }.chunked(500).forEach { dao.deleteExpensesOf(pid, it) }
            }
        }
        if (exps.isNotEmpty()) dao.insertExpenses(exps)
        if (shiftsIn.isNotEmpty()) {
            for ((pid, list) in shiftsIn.groupBy { it.personId }) {
                list.map { it.date }.distinct().chunked(500).forEach { dao.deleteShiftsOf(pid, it) }
            }
            dao.upsertShifts(shiftsIn)
        }
        return "Listo: ${work.size} días y ${exps.size} viáticos cargados" +
            (if (shiftsIn.isNotEmpty()) ", ${shiftsIn.size} turnos" else "") +
            (if (newPersons > 0) ", $newPersons personas nuevas" else "") +
            (if (newSpecials > 0) ", $newSpecials días especiales" else "") + "."
    }

    // ----- Selección de varios días -----
    val selecting = MutableStateFlow(false)
    val selected = MutableStateFlow<Set<Long>>(emptySet())      // días (epochDay) elegidos
    val assignees = MutableStateFlow<Set<Long>>(emptySet())     // personas elegidas para asignar

    fun startSelecting(first: Long?) { selecting.value = true; selected.value = if (first == null) emptySet() else setOf(first) }
    fun toggleSelected(epoch: Long) { selected.value = if (epoch in selected.value) selected.value - epoch else selected.value + epoch }
    fun setSelected(days: Set<Long>) { selected.value = days }
    fun toggleAssignee(id: Long) { assignees.value = if (id in assignees.value) assignees.value - id else assignees.value + id }
    fun exitSelecting() { selecting.value = false; selected.value = emptySet(); assignees.value = emptySet() }

    /** Marca a las personas elegidas en los días elegidos. Si viene pay lo fija (si no, usa la tarifa o deja lo que había). */
    fun assign(pay: Double?) = viewModelScope.launch {
        val days = selected.value.toList()
        val people = persons.value.filter { it.id in assignees.value }
        if (days.isEmpty() || people.isEmpty()) return@launch
        val existing = dao.workdaysOn(days)
        val out = ArrayList<Workday>()
        for (d in days) for (p in people) {
            val cur = existing.firstOrNull { it.date == d && it.personId == p.id }
            out += if (cur == null) Workday(personId = p.id, date = d, pay = pay ?: payOf(p, LocalDate.ofEpochDay(d)), expenses = 0.0)
            else cur.copy(pay = pay ?: cur.pay)
        }
        dao.upsertWorkdays(out)
    }

    /** Agrega un viático (concepto + monto) a cada persona elegida en cada día elegido donde ya va. */
    fun addExpenseToSelected(concept: String, amount: Double) = viewModelScope.launch {
        val ids = assignees.value
        val list = dao.workdaysOn(selected.value.toList()).filter { it.personId in ids }
            .map { Expense(personId = it.personId, date = it.date, concept = concept, amount = amount) }
        if (list.isNotEmpty()) dao.insertExpenses(list)
    }

    /** Borra a todas las personas de los días elegidos (y sus viáticos). */
    fun clearSelectedDays() = viewModelScope.launch {
        val days = selected.value.toList()
        if (days.isEmpty()) return@launch
        val ws = dao.workdaysOn(days)
        val ex = dao.expensesOn(days)
        val sh = dao.shiftsOn(days)
        dao.deleteWorkdaysOn(days)
        dao.deleteExpensesOn(days)
        dao.deleteShiftsOn(days)
        if (ws.isNotEmpty() || ex.isNotEmpty()) {
            offerUndo(if (days.size == 1) "Se borró el día" else "Se borraron ${days.size} días") {
                if (ws.isNotEmpty()) dao.upsertWorkdays(ws)
                if (ex.isNotEmpty()) dao.upsertExpenses(ex)
                if (sh.isNotEmpty()) dao.upsertShifts(sh)
            }
        }
    }

    /**
     * Copia a los días indicados lo que había 7 días antes: quién fue, la nota y los viáticos.
     * El pago se calcula con la tarifa y los días especiales de la fecha nueva. No pisa lo que ya está cargado.
     */
    fun repeatPreviousWeek(targets: List<Long>) = viewModelScope.launch {
        if (targets.isEmpty()) return@launch
        val srcWork = dao.workdaysOn(targets.map { it - 7 })
        val dstWork = dao.workdaysOn(targets)
        val srcExp = dao.expensesOn(targets.map { it - 7 })
        val srcShifts = dao.shiftsOn(targets.map { it - 7 })
        val byId = persons.value.associateBy { it.id }
        val newWork = ArrayList<Workday>()
        val newExp = ArrayList<Expense>()
        val newShifts = ArrayList<Shift>()
        for (w in srcWork) {
            val target = w.date + 7
            if (target !in targets) continue
            val p = byId[w.personId] ?: continue
            if (dstWork.any { it.personId == w.personId && it.date == target }) continue
            // Los turnos se copian con el pago recalculado para la fecha nueva
            val copied = srcShifts.filter { it.personId == w.personId && it.date == w.date }.map { sft ->
                sft.copy(id = 0, date = target, pay = shiftPayFor(p, sft.placeId, LocalDate.ofEpochDay(target), sft.startMin, sft.endMin))
            }
            newShifts += copied
            val shiftSum = copied.sumOf { it.pay }
            newWork += Workday(
                personId = p.id, date = target,
                pay = if (shiftSum > 0.0) shiftSum else payOf(p, LocalDate.ofEpochDay(target)),
                expenses = 0.0, note = w.note
            )
            srcExp.filter { it.personId == w.personId && it.date == w.date }.forEach {
                newExp += Expense(personId = p.id, date = target, concept = it.concept, amount = it.amount)
            }
        }
        if (newWork.isEmpty()) {
            info("No había nada para copiar de la semana anterior")
            return@launch
        }
        dao.upsertWorkdays(newWork)
        if (newExp.isNotEmpty()) dao.insertExpenses(newExp)
        if (newShifts.isNotEmpty()) dao.upsertShifts(newShifts)
        offerUndo("Se copiaron ${newWork.size} días de la semana anterior") {
            for (w in newWork) {
                dao.deleteWorkday(w.personId, w.date)
                dao.deleteExpensesOfDay(w.personId, w.date)
                dao.deleteShiftsOfDay(w.personId, w.date)
            }
        }
    }

    fun unassign() = viewModelScope.launch {
        val people = persons.value.filter { it.id in assignees.value }
        val days = selected.value.toList()
        val ids = people.map { it.id }.toSet()
        val ws = dao.workdaysOn(days).filter { it.personId in ids }
        val ex = ids.flatMap { dao.expensesOf(it, days) }
        val sh = ids.flatMap { dao.shiftsOf(it, days) }
        for (d in days) for (p in people) {
            dao.deleteWorkday(p.id, d)
            dao.deleteExpensesOfDay(p.id, d)
            dao.deleteShiftsOfDay(p.id, d)
        }
        if (ws.isNotEmpty()) {
            offerUndo("Se quitó a " + people.joinToString { it.name }) {
                dao.upsertWorkdays(ws)
                if (ex.isNotEmpty()) dao.upsertExpenses(ex)
                if (sh.isNotEmpty()) dao.upsertShifts(sh)
            }
        }
    }

    init { viewModelScope.launch { seedConcepts() } }

    /** Tipos de viático de arranque (el monto habitual lo ponés vos en la pestaña Personas). */
    private suspend fun seedConcepts() {
        if (prefs.getBoolean("conceptsSeeded", false)) return
        if (dao.conceptCount() == 0) {
            listOf("Colectivo", "Uber", "Remis").forEach { dao.upsertConcept(ExpenseConcept(it, 0.0)) }
        }
        prefs.edit().putBoolean("conceptsSeeded", true).apply()
    }

    fun toggle(p: Person, date: LocalDate, on: Boolean) = viewModelScope.launch {
        if (on) dao.upsertWorkday(Workday(personId = p.id, date = date.toEpochDay(), pay = payOf(p, date), expenses = 0.0))
        else {
            val d = date.toEpochDay()
            val ws = dao.workdaysOn(listOf(d)).filter { it.personId == p.id }
            val ex = dao.expensesOf(p.id, listOf(d))
            val sh = dao.shiftsOf(p.id, listOf(d))
            dao.deleteWorkday(p.id, d)
            dao.deleteExpensesOfDay(p.id, d)
            dao.deleteShiftsOfDay(p.id, d)
            if (ws.isNotEmpty()) {
                offerUndo("Se quitó a ${p.name}") {
                    dao.upsertWorkdays(ws)
                    if (ex.isNotEmpty()) dao.upsertExpenses(ex)
                    if (sh.isNotEmpty()) dao.upsertShifts(sh)
                }
            }
        }
    }

    fun saveWorkday(w: Workday) = viewModelScope.launch { dao.upsertWorkday(w) }

    fun savePerson(p: Person, applyToExisting: Boolean) = viewModelScope.launch {
        val id = if (p.id == 0L) dao.insertPerson(p) else { dao.updatePerson(p); p.id }
        if (applyToExisting) {
            val person = p.copy(id = id)
            dao.upsertWorkdays(dao.workdaysOfPerson(id).map { repriceWorkday(it, person) })
        }
    }

    fun deletePerson(p: Person) = viewModelScope.launch { dao.deletePerson(p) }
}
