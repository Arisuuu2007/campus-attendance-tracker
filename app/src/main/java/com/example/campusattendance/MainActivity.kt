package com.example.campusattendance

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.example.campusattendance.data.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Teal = Color(0xFF00796B)
private val TealSoft = Color(0xFFE0F2EF)
private val weekdays = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
private val statusChoices = listOf("Present", "Absent", "Late", "Cancelled")
private val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private fun minuteOfDay(value:String):Int = try { java.time.LocalTime.parse(value.trim().uppercase(Locale.US),timeFmt).toSecondOfDay()/60 } catch (_:Exception) { Int.MAX_VALUE }

class MainActivity : ComponentActivity() {
    private val dao by lazy { AttendanceDb.get(this).dao() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("sample_initialized", false)) {
                if (dao.allSubjects().isEmpty()) seed(dao)
                prefs.edit().putBoolean("sample_initialized", true).apply()
            }
        }
        setContent { TrackerApp(this, dao) }
    }
}

private suspend fun seed(dao: AttendanceDao) {
    val seeds = listOf(
        Subject(code="BAD4T13", name="Theory of Computation"), Subject(code="BAD4P13", name="Operating System"),
        Subject(code="BAD4T14", name="Operating System Lab"), Subject(code="BMD4T15", name="Statistics for AI & DS"),
        Subject(code="BMD4P15", name="Statistics for AI & DS Lab"), Subject(code="BOE4T02", name="Open Elective II (Python for Data Science)"),
        Subject(code="BVS4P02", name="Vocational Course-2 (IoT Lab)"), Subject(code="BAE4T02", name="Business Correspondence & Technical Writing"),
        Subject(code="BVE4T02", name="Environmental Science")
    )
    val ids = seeds.associate { it.code to dao.addSubject(it) }
    suspend fun slot(code: String, day: Int, from: String, until: String, room: String = "106") {
        ids[code]?.let { dao.addSlot(ClassSlot(subjectId=it, weekday=day, start=from, end=until, room=room)) }
    }
    for (day in 2..7) slot("BVS4P02", day, "9:00 AM", "10:00 AM")
    for (day in listOf(2,3,4,7)) slot("BAD4T13", day, "10:00 AM", "11:00 AM")
    slot("BAD4P13",2,"11:00 AM","1:00 PM","AI Lab/DS Lab")
    slot("BAD4P13",3,"11:00 AM","1:00 PM","AI Lab/DS Lab")
    slot("BAD4P13",4,"11:00 AM","12:00 PM")
    slot("BMD4T15",4,"12:00 PM","1:00 PM")
    slot("BMD4P15",4,"1:00 PM","3:00 PM","AI Lab/DS Lab")
    slot("BOE4T02",2,"1:00 PM","2:00 PM")
    slot("BOE4T02",3,"1:00 PM","2:00 PM")
    for (day in listOf(5,6)) {
        slot("BAD4P13",day,"10:00 AM","11:00 AM")
        slot("BVE4T02",day,"11:00 AM","12:00 PM")
        slot("BMD4T15",day,"12:00 PM","1:00 PM")
        slot("BAE4T02",day,"1:00 PM","2:00 PM")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackerApp(context: Context, dao: AttendanceDao) {
    val subjects by dao.subjects().collectAsState(initial=emptyList())
    val slots by dao.slots().collectAsState(initial=emptyList())
    val records by dao.records().collectAsState(initial=emptyList())
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var minimum by remember { mutableFloatStateOf(prefs.getFloat("minimum",75f)) }
    var page by remember { mutableStateOf("Today") }
    var dialog by remember { mutableStateOf<String?>(null) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var editingSlot by remember { mutableStateOf<ClassSlot?>(null) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(makeBackup(dao)) }; message="Backup exported" }
            catch (e: Exception) { message="Export failed: ${e.localizedMessage}" }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Cannot read file")
                restoreBackup(dao, text); message="Backup imported"
            } catch (e: Exception) { message="Import failed: ${e.localizedMessage ?: "Invalid backup"}" }
        }
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary=Color(0xFF80CBC4), secondary=Color(0xFF80CBC4)) else lightColorScheme(primary=Teal, secondary=Teal)) {
        Scaffold(topBar={ TopAppBar(title={ Column { Text("Campus Attendance", fontWeight=FontWeight.Bold); Text("●  Fully Offline", style=MaterialTheme.typography.labelSmall, color=MaterialTheme.colorScheme.primary) } }) },
            bottomBar={ NavigationBar { listOf("Today","Subjects","Timetable","History","Settings").forEach { label -> NavigationBarItem(selected=page==label,onClick={page=label},icon={ Icon(when(label){"Today"->Icons.Default.Home;"Subjects"->Icons.Default.Book;"Timetable"->Icons.Default.DateRange;"History"->Icons.Default.History;else->Icons.Default.Settings},contentDescription=label) },label={Text(label)}) } } }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp)) {
                when(page) {
                    "Today" -> TodayScreen(subjects,slots,records,dao,selectedDate, {selectedDate=it}, minimum) { slot,record,status -> scope.launch { dao.putAttendance(Attendance(id=record?.id?:0,slotId=slot.id,subjectId=slot.subjectId,date=selectedDate.format(dateFmt),status=status)) } }
                    "Subjects" -> SubjectsScreen(subjects,slots,records,minimum,{editingSubject=it;dialog="subject"},{ s -> scope.launch { dao.deleteAttendanceForSubject(s.id); slots.filter{it.subjectId==s.id}.forEach { dao.deleteSlot(it) }; dao.deleteSubject(s) } },{dialog="subject";editingSubject=null})
                    "Timetable" -> TimetableScreen(subjects,slots,{editingSlot=it;dialog="slot"},{s->scope.launch { dao.deleteSlot(s) }},{dialog="slot";editingSlot=null})
                    "History" -> HistoryScreen(subjects,slots,records,dao,selectedDate,{selectedDate=it},{id->scope.launch{dao.deleteAttendance(id)}})
                    else -> SettingsScreen(dark,{dark=it;prefs.edit().putBoolean("dark",it).apply()},minimum,{minimum=it;prefs.edit().putFloat("minimum",it).apply()}, {export.launch("campus-attendance-backup.json")},{import.launch(arrayOf("application/json","text/*"))},{scope.launch{dao.allRecords().forEach{dao.deleteAttendance(it.id)};dao.allSlots().forEach{dao.deleteSlot(it)};dao.allSubjects().forEach{dao.deleteSubject(it)};message="All data deleted from this device"}})
                }
            }
        }
        if (dialog=="subject") SubjectDialog(editingSubject, {dialog=null}, {code,name,m -> scope.launch { if(editingSubject==null) dao.addSubject(Subject(code=code,name=name,minimum=m)) else dao.updateSubject(editingSubject!!.copy(code=code,name=name,minimum=m)); dialog=null } })
        if (dialog=="slot") SlotDialog(subjects,editingSlot,{dialog=null},{s->scope.launch { try {if(editingSlot==null) dao.addSlot(s) else dao.updateSlot(s.copy(id=editingSlot!!.id)); dialog=null} catch(_:Exception){message="That subject already has a class at this time"} }})
        if (message.isNotBlank()) AlertDialog(onDismissRequest={message=""},title={Text("Campus Attendance")},text={Text(message)},confirmButton={TextButton(onClick={message=""}){Text("OK")}})
    }
}

@Composable private fun TodayScreen(subjects: List<Subject>, slots: List<ClassSlot>, records: List<Attendance>, dao: AttendanceDao, date: LocalDate, onDate:(LocalDate)->Unit, minimum:Float, onMark:(ClassSlot,Attendance?,String)->Unit) {
    val total=records.count{it.status!="Cancelled"}; val attended=records.count{it.status=="Present"||it.status=="Late"}; val pct=if(total==0)0 else attended*100/total
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=14.dp)) {
        item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){ Column { Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={onDate(date.minusDays(1))},contentPadding=PaddingValues(horizontal=4.dp)){Text("‹")};Text(date.format(DateTimeFormatter.ofPattern("EEEE, MMM d",Locale.getDefault())),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);TextButton(onClick={onDate(date.plusDays(1))},contentPadding=PaddingValues(horizontal=4.dp)){Text("›")}};Text("Your day at a glance",color=MaterialTheme.colorScheme.onSurfaceVariant) }; Text("$pct%",style=MaterialTheme.typography.headlineMedium,color=if(pct<minimum)Color(0xFFC62828) else Teal,fontWeight=FontWeight.Bold) } }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("Present",records.count{it.status=="Present"}.toString());Metric("Absent",records.count{it.status=="Absent"}.toString());Metric("Late",records.count{it.status=="Late"}.toString());Metric("Cancelled",records.count{it.status=="Cancelled"}.toString());Metric("Total",records.size.toString()) } }
        item { Text("Scheduled classes",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
        val day=date.dayOfWeek.value % 7 + 1
        val todays=slots.filter{it.weekday==day}.sortedBy{minuteOfDay(it.start)}
        if(todays.isEmpty()) item { Card { Text("No classes scheduled for this day.",Modifier.padding(18.dp)) } }
        items(todays,key={"${it.id}-${date}"}) { slot ->
            val subject=subjects.find{it.id==slot.subjectId}; val record=records.find{it.slotId==slot.id&&it.date==date.format(dateFmt)}
            Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text(subject?.name?:"Removed subject",fontWeight=FontWeight.SemiBold);Text("${slot.start} – ${slot.end}  ·  ${slot.room}",color=MaterialTheme.colorScheme.onSurfaceVariant)};Text(record?.status?:"Not marked",color=Teal)}
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){statusChoices.forEach { status-> FilterChip(selected=record?.status==status,onClick={onMark(slot,record,status)},label={Text(status)}) } }
            } }
        }
    }
}

@Composable private fun Metric(label:String,value:String) { Card(Modifier.width(76.dp),shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=TealSoft)){Column(Modifier.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){Text(value,fontWeight=FontWeight.Bold,color=Teal);Text(label,style=MaterialTheme.typography.labelSmall)}} }

@Composable private fun SubjectsScreen(subjects:List<Subject>,slots:List<ClassSlot>,records:List<Attendance>,minimum:Float,onEdit:(Subject)->Unit,onDelete:(Subject)->Unit,onAdd:()->Unit) {
    LazyColumn(contentPadding=PaddingValues(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("Subjects",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold);Button(onClick=onAdd){Icon(Icons.Default.Add,null);Text(" Add")}} }
        if(subjects.isEmpty()) item { Text("No subjects yet. Add a subject to get started.") }
        items(subjects,key={it.id}) { sub ->
            val classIds=slots.filter{it.subjectId==sub.id}.map{it.id}.toSet()
            val rows=records.filter{it.slotId in classIds && it.status!="Cancelled"}; val attended=rows.count{it.status=="Present"||it.status=="Late"}; val pct=if(rows.isEmpty())0 else attended*100/rows.size
            Card(shape=RoundedCornerShape(18.dp)){Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(sub.name,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium);Text(sub.code,color=MaterialTheme.colorScheme.onSurfaceVariant)};Text("$pct%",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=if(pct<sub.minimum)Color(0xFFC62828) else Teal)}
                LinearProgressIndicator(progress={pct/100f},modifier=Modifier.fillMaxWidth(),color=if(pct<sub.minimum)Color(0xFFC62828) else Teal)
                Text("${rows.count{it.status=="Present"}} present · ${rows.count{it.status=="Absent"}} absent · ${rows.count{it.status=="Late"}} late · ${records.count{it.slotId in classIds&&it.status=="Cancelled"}} cancelled · ${rows.size} counted",style=MaterialTheme.typography.bodySmall)
                Text("Required ${sub.minimum.toInt()}%${if(pct<sub.minimum)" · Below requirement" else " · On track"}",color=if(pct<sub.minimum)Color(0xFFC62828) else Teal,style=MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement=Arrangement.End,modifier=Modifier.fillMaxWidth()){TextButton(onClick={onEdit(sub)}){Text("Edit")};TextButton(onClick={onDelete(sub)}){Text("Delete")}}
            }}
        }
    }
}

@Composable private fun TimetableScreen(subjects:List<Subject>,slots:List<ClassSlot>,onEdit:(ClassSlot)->Unit,onDelete:(ClassSlot)->Unit,onAdd:()->Unit) {
    LazyColumn(contentPadding=PaddingValues(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("Weekly timetable",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold);Button(onClick=onAdd){Icon(Icons.Default.Add,null);Text(" Add")}} }
        weekdays.drop(1).forEachIndexed { idx,day ->
            val dayNum=idx+2; val classes=slots.filter{it.weekday==dayNum}.sortedBy{minuteOfDay(it.start)}
            if(classes.isNotEmpty()) item { Text(day,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=8.dp)) }
            items(classes,key={it.id}) { slot -> Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(subjects.find{it.id==slot.subjectId}?.name?:"Subject",fontWeight=FontWeight.SemiBold);Text("${slot.start} – ${slot.end} · ${slot.room}",style=MaterialTheme.typography.bodySmall)};TextButton(onClick={onEdit(slot)}){Text("Edit")};TextButton(onClick={onDelete(slot)}){Text("Remove")}} } }
        }
    }
}

@Composable private fun HistoryScreen(subjects:List<Subject>,slots:List<ClassSlot>,records:List<Attendance>,dao:AttendanceDao,date:LocalDate,onDate:(LocalDate)->Unit,onDelete:(Long)->Unit) {
    var chosenSubject by remember { mutableStateOf<Long?>(null) }; var dropdown by remember{mutableStateOf(false)}; var changeRecord by remember{mutableStateOf<Attendance?>(null)}; val scope= rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(top=12.dp)) {
        Text("Attendance history",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()) { TextButton(onClick={onDate(date.minusDays(1))}){Text("‹ Previous")};Text(date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),fontWeight=FontWeight.SemiBold);TextButton(onClick={onDate(date.plusDays(1))}){Text("Next ›")} }
        Box { OutlinedButton(onClick={dropdown=true}){Text(subjects.find{it.id==chosenSubject}?.name?:"All subjects")};DropdownMenu(expanded=dropdown,onDismissRequest={dropdown=false}){DropdownMenuItem(text={Text("All subjects")},onClick={chosenSubject=null;dropdown=false});subjects.forEach{sub->DropdownMenuItem(text={Text(sub.name)},onClick={chosenSubject=sub.id;dropdown=false})} } }
        val slotIds=slots.filter{chosenSubject==null||it.subjectId==chosenSubject}.associateBy{it.id}
        LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=10.dp)) { val found=records.filter{it.date==date.format(dateFmt)&&(chosenSubject==null||it.subjectId==chosenSubject)}; if(found.isEmpty()) item{Text("No attendance records for this date.",modifier=Modifier.padding(12.dp))};items(found,key={it.id}){r->val slot=slotIds[r.slotId];Card{Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(subjects.find{it.id==r.subjectId}?.name?:"Subject",fontWeight=FontWeight.SemiBold);Text("${slot?.start.orEmpty()} · ${r.status} · ${r.note}",style=MaterialTheme.typography.bodySmall)};TextButton(onClick={changeRecord=r}){Text("Edit")};TextButton(onClick={onDelete(r.id)}){Text("Delete")}}} } }
    }
    changeRecord?.let { r-> AlertDialog(onDismissRequest={changeRecord=null},title={Text("Edit attendance")},text={Column{statusChoices.forEach{status->TextButton(onClick={scope.launch{dao.putAttendance(r.copy(status=status));changeRecord=null}}){Text(status)}}}},confirmButton={TextButton(onClick={changeRecord=null}){Text("Done")}}) }
}

@Composable private fun SubjectDialog(item:Subject?,onDismiss:()->Unit,onSave:(String,String,Double)->Unit){
    var code by remember(item){mutableStateOf(item?.code?:"")};var name by remember(item){mutableStateOf(item?.name?:"")};var min by remember(item){mutableStateOf((item?.minimum?:75.0).toString())}
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(item==null)"Add subject" else "Edit subject")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(code,{code=it},label={Text("Subject code")},singleLine=true);OutlinedTextField(name,{name=it},label={Text("Subject name")},singleLine=true);OutlinedTextField(min,{min=it.filter{c->c.isDigit()||c=='.'}},label={Text("Minimum attendance %")},singleLine=true)}},confirmButton={TextButton(enabled=code.isNotBlank()&&name.isNotBlank()&&(min.toDoubleOrNull()?:-1.0) in 0.0..100.0,onClick={onSave(code.trim(),name.trim(),min.toDouble())}){Text("Save")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SlotDialog(subjects:List<Subject>,item:ClassSlot?,onDismiss:()->Unit,onSave:(ClassSlot)->Unit){
    var subjectId by remember(item,subjects){mutableLongStateOf(item?.subjectId?:subjects.firstOrNull()?.id?:0)};var day by remember(item){mutableIntStateOf(item?.weekday?:2)};var start by remember(item){mutableStateOf(item?.start?:"9:00 AM")};var end by remember(item){mutableStateOf(item?.end?:"10:00 AM")};var room by remember(item){mutableStateOf(item?.room?:"")};var menu by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(item==null)"Add class" else "Edit class")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Box{OutlinedButton(onClick={menu="subject"}){Text(subjects.find{it.id==subjectId}?.name?:"Choose subject")};DropdownMenu(expanded=menu=="subject",onDismissRequest={menu=""}){subjects.forEach{s->DropdownMenuItem(text={Text(s.name)},onClick={subjectId=s.id;menu=""})}}
        }
        Box{OutlinedButton(onClick={menu="day"}){Text(weekdays.getOrElse(day-1){"Monday"})};DropdownMenu(expanded=menu=="day",onDismissRequest={menu=""}){weekdays.drop(1).forEachIndexed{i,label->DropdownMenuItem(text={Text(label)},onClick={day=i+2;menu=""})}}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(start,{start=it},modifier=Modifier.weight(1f),label={Text("Start (e.g. 9:30 AM)")},singleLine=true);OutlinedTextField(end,{end=it},modifier=Modifier.weight(1f),label={Text("End time")},singleLine=true)}
        OutlinedTextField(room,{room=it},label={Text("Room / note (optional)")},singleLine=true)
    }},confirmButton={TextButton(enabled=subjectId>0&&minuteOfDay(start)<minuteOfDay(end)&&minuteOfDay(end)!=Int.MAX_VALUE,onClick={onSave(ClassSlot(id=item?.id?:0,subjectId=subjectId,weekday=day,start=start.trim().uppercase(Locale.US),end=end.trim().uppercase(Locale.US),room=room))}){Text("Save")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@Composable private fun SettingsScreen(dark:Boolean,onDark:(Boolean)->Unit,minimum:Float,onMinimum:(Float)->Unit,onExport:()->Unit,onImport:()->Unit,onClear:()->Unit){
    var confirm by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Text("Settings",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        Card{Column(Modifier.padding(16.dp)){Text("Your attendance goal",fontWeight=FontWeight.Bold);Text("Overall minimum: ${minimum.toInt()}%",style=MaterialTheme.typography.bodyMedium);Slider(value=minimum,onValueChange=onMinimum,valueRange=0f..100f,steps=19)} }
        Card{Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Column{Text("Dark mode",fontWeight=FontWeight.SemiBold);Text("Use a darker color scheme",style=MaterialTheme.typography.bodySmall)};Switch(checked=dark,onCheckedChange=onDark)} }
        Text("Local backup",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
        OutlinedButton(onClick=onExport,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.FileDownload,null);Text("  Export backup (JSON)")}
        OutlinedButton(onClick=onImport,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.FileUpload,null);Text("  Import backup (JSON)")}
        Text("Backups use Android’s document picker and stay wherever you save or select them.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        Text("Sample timetable",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
        Text("A sample set based on the attached college timetable is included on first launch. Delete it here or remove individual subjects and classes.",style=MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick={confirm=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFC62828))){Icon(Icons.Default.Delete,null);Text("  Delete all data from this device")}
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Delete all data?")},text={Text("This permanently removes all subjects, timetable classes, and attendance records from this device.")},confirmButton={TextButton(onClick={confirm=false;onClear()}){Text("Delete")}},dismissButton={TextButton(onClick={confirm=false}){Text("Keep data")}})
}

private suspend fun makeBackup(dao:AttendanceDao):String {
    val root=JSONObject().put("format","campus-attendance-v1");val ss=JSONArray();dao.allSubjects().forEach{s->ss.put(JSONObject().put("id",s.id).put("code",s.code).put("name",s.name).put("minimum",s.minimum))};val tt=JSONArray();dao.allSlots().forEach{s->tt.put(JSONObject().put("id",s.id).put("subjectId",s.subjectId).put("weekday",s.weekday).put("start",s.start).put("end",s.end).put("room",s.room))};val aa=JSONArray();dao.allRecords().forEach{a->aa.put(JSONObject().put("id",a.id).put("slotId",a.slotId).put("subjectId",a.subjectId).put("date",a.date).put("status",a.status).put("note",a.note))};return root.put("subjects",ss).put("timetable",tt).put("attendance",aa).toString(2)
}

private suspend fun restoreBackup(dao:AttendanceDao,text:String){
    val root=JSONObject(text);require(root.optString("format")=="campus-attendance-v1"){"Unsupported backup format"}
    val ss=root.getJSONArray("subjects");val tt=root.getJSONArray("timetable");val aa=root.getJSONArray("attendance")
    val subjects=(0 until ss.length()).map{val o=ss.getJSONObject(it);Subject(o.getLong("id"),o.getString("code"),o.getString("name"),o.optDouble("minimum",75.0))}
    val slots=(0 until tt.length()).map{val o=tt.getJSONObject(it);ClassSlot(o.getLong("id"),o.getLong("subjectId"),o.getInt("weekday"),o.getString("start"),o.getString("end"),o.optString("room"))}
    val records=(0 until aa.length()).map{val o=aa.getJSONObject(it);Attendance(o.getLong("id"),o.getLong("slotId"),o.getLong("subjectId"),o.getString("date"),o.getString("status"),o.optString("note"))}
    require(subjects.map{it.id}.toSet().size==subjects.size&&slots.map{it.id}.toSet().size==slots.size&&records.map{it.id}.toSet().size==records.size){"Duplicate IDs in backup"}
    require(slots.map{"${it.weekday}|${it.start}|${it.subjectId}"}.toSet().size==slots.size){"Duplicate class times in backup"}
    require(records.map{"${it.slotId}|${it.date}"}.toSet().size==records.size&&records.all{it.status in statusChoices}){"Duplicate or invalid attendance records"}
    require(slots.all{s->subjects.any{it.id==s.subjectId}}&&records.all{a->subjects.any{it.id==a.subjectId}}){"Backup references missing subjects"}
    dao.clearAttendance();dao.clearSlots();dao.clearSubjects();subjects.forEach{dao.addSubject(it)};slots.forEach{dao.addSlot(it)};records.forEach{dao.putAttendance(it)}
}
