#include "controller.h"
#include <QStandardPaths>
#include <QDir>
#include <QClipboard>
#include <QDesktopServices>
#include <QFileInfo>

MainController::MainController(IBackend& m,MainView& v):model(m),view(v){
    view.setDark(QSettings().value("dark",false).toBool());
    selected=QSettings().value("chat").toString();
    const auto data=QStandardPaths::writableLocation(QStandardPaths::AppLocalDataLocation);QDir().mkpath(data);
    toolRepository=std::make_unique<haslo::JsonRepository<haslo::Tool>>(data+"/tools.json");
    try{auto tools=toolRepository->load();if(tools.empty()){tools=haslo::defaultTools();toolRepository->save(tools);}view.setTools(std::move(tools));}catch(const std::exception& e){view.setTools(haslo::defaultTools());view.showError(e.what());}
    model.request("/api/tools/catalog",{},"GET",[this](QJsonValue value){if(value.toArray().isEmpty())return;std::vector<haslo::Tool> tools;for(const auto& row:value.toArray())tools.push_back(haslo::Tool::fromJson(row.toObject()));toolRepository->save(tools);view.setTools(std::move(tools));});
    commands["connections.refresh"]=std::make_shared<haslo::CallbackCommand>([this]{refreshConnections();});
    commands["keys.refresh"]=std::make_shared<haslo::CallbackCommand>([this]{model.request("/api/keys",{},"GET",[this](QJsonValue v){keyRows=v.toArray();view.setKeys(keyRows);});});
    commands["notes.list"]=std::make_shared<haslo::CallbackCommand>([this]{model.request("/api/brain",{},"GET",[this](QJsonValue v){view.setNotes(v.toObject()["notes"].toArray());});});
    commands["alerts.list"]=std::make_shared<haslo::CallbackCommand>([this]{model.request("/api/alerts",{},"GET",[this](QJsonValue v){view.setAlerts(v.toObject()["alerts"].toArray());});});
    connect(&view,&MainView::intent,this,[this](QString a,QJsonObject p){try{dispatch(a,p);}catch(const std::exception& error){view.showError(error.what());}});
    connect(&model,&IBackend::failed,this,[this](const QString& message,const QString& path){if(path=="/api/status")return;if(path=="/chat"&&task.state()==haslo::TaskState::Running){task.finish(false);view.setSending(false);}view.showError(message);});
    connect(&model,&IBackend::requestFinished,this,[this]{pollPending=false;});
    connect(&timer,&QTimer::timeout,this,[this]{refresh();});timer.start(7000);refresh();refreshCatalog();refreshConnections();commands["keys.refresh"]->execute();
}
void MainController::refresh(){
    if(pollPending)return;pollPending=true;
    model.request("/api/status",{},"GET",[this](QJsonValue v){statusData=v.toObject();view.setStatus(statusData);view.setConnection("whatsapp",statusData["whatsapp"].toObject()["detail"].toString());if(statusData["whatsapp"].toObject()["status"]=="qr")model.image("/api/whatsapp/qr",[this](QByteArray data){view.setQr(data);});});
    if(view.activePage()==1&&!selected.isEmpty()&&task.state()!=haslo::TaskState::Running){
        const auto id=selected;model.request("/api/chats/"+id,{},"GET",[this,id](QJsonValue v){if(selected!=id||view.activePage()!=1||task.state()==haslo::TaskState::Running)return;const auto chat=v.toObject();if(chat["messages"]!=currentChat["messages"]){currentChat=chat;view.showChat(chat);}});
    }
}
void MainController::refreshCatalog(){model.request("/api/chats/projects/catalog",{},"GET",[this](QJsonValue v){auto catalog=v.toObject();view.setCatalog(catalog,selected);if(selected.isEmpty()&&!catalog["chats"].toArray().isEmpty()){selected=catalog["chats"].toArray().first().toObject()["id"].toString();}});}
void MainController::refreshConnections(){
    model.request("/api/admin/settings",{},"GET",[this](QJsonValue v){settingsData=v.toObject();const auto g=settingsData["google_connection"].toObject();view.setConnection("google",(g["authorized"].toBool()?QString("Autorizado"):QString("Sin autorización"))+"\n"+g["account"].toString()+"\n"+g["credential_file"].toString());view.setConnection("dutic",settingsData["dutic_configured"].toBool()?"Calendario configurado":"Sin configurar");});
    model.request("/api/telegram/status",{},"GET",[this](QJsonValue v){const auto o=v.toObject();view.setConnection("telegram",o["status"].toString()+"\n"+o["detail"].toString());});
    model.request("/api/whatsapp/session",{},"GET",[this](QJsonValue v){const auto o=v.toObject();view.setConnection("whatsapp",o["status"].toString()+"\n"+o["phone"].toString()+"\n"+o["detail"].toString());if(o["status"]=="qr")model.image("/api/whatsapp/qr",[this](QByteArray b){view.setQr(b);});});
}
void MainController::openChat(const QString& id){
    if(task.state()==haslo::TaskState::Running){view.showInformation("Respuesta en curso","Espera a que termine la respuesta antes de cambiar de conversación.");return;}
    selected=id;QSettings().setValue("chat",id);model.request("/api/chats/"+id,{},"GET",[this,id](QJsonValue v){if(selected!=id)return;currentChat=v.toObject();view.showChat(currentChat);refreshCatalog();});
}
void MainController::send(const QString& text){
    haslo::require(!text.trimmed().isEmpty(),"Escribe un mensaje");
    if(task.state()==haslo::TaskState::Running)return;
    if(selected.isEmpty()){model.request("/api/chats",{},"POST",[this,text](QJsonValue v){selected=v.toObject()["id"].toString();send(text);});return;}
    task.begin();view.setSending(true);view.setInput("");view.appendMessage("user",text);
    model.request("/chat",{{"message",text},{"sender","haslo-desktop"},{"source","dashboard"},{"chat_id",selected}},"POST",[this](QJsonValue v){if(task.state()==haslo::TaskState::Running)task.finish(true);view.setSending(false);const auto result=v.toObject();view.appendMessage("agent",result["reply"].toString());view.showAttachments(result);const auto chat=result["chat_id"].toString();if(!chat.isEmpty())selected=chat;refreshCatalog();});
}
void MainController::remove(const QString& title,const QString& path){view.confirm(title,"Esta acción elimina los datos seleccionados. ¿Continuar?",[this,path]{model.request(path,{},"DELETE",[this,path](QJsonValue){refreshConnections();refreshCatalog();commands["keys.refresh"]->execute();if(path.startsWith("/api/brain/"))commands["notes.list"]->execute();if(path.startsWith("/api/alerts/"))commands["alerts.list"]->execute();});});}
void MainController::configureProfile(const QString& extra,const QString& value){
    const auto values=settingsData["values"].toObject();
    QJsonObject payload={{"institutional_email",values["institutional_email"]},{"google_calendar_id",values["google_calendar_id"]},{"allowed_phone_number",values["allowed_phone_number"]},{"bot_prefix",values["bot_prefix"]}};
    if(!extra.isEmpty())payload[extra]=value;
    model.request("/api/admin/settings",payload,"POST",[this](QJsonValue v){if(v.toObject()["restart_whatsapp"].toBool())model.request("/api/whatsapp/restart",{},"POST");refreshConnections();});
}
void MainController::editKey(const QJsonObject& row){
    view.editForm(row.isEmpty()?"Agregar clave API":"Editar clave API",{{"label","Nombre",row["label"].toString()},{"provider","Proveedor",row["provider"].toString("gemini"),false,false,{"gemini","glm"}},{"secret","Clave (vacío conserva la actual)","",true}},[this,row](QJsonObject values){haslo::require(!values["label"].toString().trimmed().isEmpty(),"La clave necesita un nombre");model.request("/api/keys"+(row.isEmpty()?QString{}:"/"+row["id"].toString()),values,row.isEmpty()?"POST":"PUT",[this](QJsonValue){commands["keys.refresh"]->execute();});});
}
void MainController::dispatch(const QString& action,const QJsonObject& p){
    if(commands.contains(action)){commands[action]->execute();return;}
    if(action=="navigate"){const int index=p["index"].toInt();if(index==1){if(selected.isEmpty())dispatch("chat.create",{});else openChat(selected);}if(index==3)refreshConnections();if(index==4)commands["keys.refresh"]->execute();return;}
    if(action=="theme"){QSettings().setValue("dark",p["dark"].toBool());return;}
    if(action=="chat.open"){openChat(p["id"].toString());return;}
    if(action=="chat.send"){send(p["text"].toString());return;}
    if(action=="chat.create"){QJsonObject body;if(!p["project_id"].toString().isEmpty())body["project_id"]=p["project_id"];model.request("/api/chats",body,"POST",[this](QJsonValue v){openChat(v.toObject()["id"].toString());});return;}
    if(action=="project.create"){view.editForm("Nuevo proyecto",{{"title","Nombre",""}},[this](QJsonObject data){model.request("/api/chats/projects/create",data,"POST",[this](QJsonValue v){openChat(v.toObject()["chat_id"].toString());});});return;}
    if(action=="project.rename"||action=="chat.rename"){
        const bool project=action.startsWith("project");const auto id=p["id"].toString();view.editForm("Renombrar",{{"title","Nombre",p["title"].toString()}},[this,project,id](QJsonObject values){if(project)model.request("/api/chats/projects/"+id,values,"PUT",[this](QJsonValue){refreshCatalog();});else model.request("/api/chats/"+id,{},"GET",[this,id,values](QJsonValue v){auto body=v.toObject();body["title"]=values["title"];model.request("/api/chats/"+id,body,"PUT",[this,id](QJsonValue){openChat(id);});});});return;
    }
    if(action=="project.delete"||action=="chat.delete"){const auto path="/api/chats/"+(action.startsWith("project")?QString("projects/"):QString{})+p["id"].toString();view.confirm("Eliminar","Se eliminará el historial. Los archivos del proyecto se conservarán.",[this,path]{model.request(path,{},"DELETE",[this](QJsonValue){selected.clear();currentChat={};view.showChat({{"title","Selecciona una conversación"}});refreshCatalog();});});return;}
    if(action=="chat.context"){
        if(selected.isEmpty())return;
        model.request("/api/chats/"+selected,{},"GET",[this](QJsonValue v){auto chat=v.toObject();view.editForm("Contexto y ahorro de tokens",{{"title","Nombre",chat["title"].toString()},{"context","Contexto guardado",chat["context"].toString(),false,true},{"turns","Intercambios recientes",QString::number(chat["turns"].toInt()),false,false,{"0","2","4","8","20"}}},[this,chat](QJsonObject values)mutable{values["turns"]=values["turns"].toString().toInt();values["project_id"]=chat["project_id"];model.request("/api/chats/"+selected,values,"PUT",[this](QJsonValue){openChat(selected);});});});return;
    }
    if(action=="tool.prompt"){view.setInput(p["prompt"].toString());return;}
    if(action=="wa.restart"||action=="wa.qr"){const auto path=action=="wa.qr"?QString("/api/whatsapp/disconnect"):QString("/api/whatsapp/restart");view.confirm("Vincular WhatsApp",action=="wa.qr"?"Se eliminará la sesión local actual para generar un QR nuevo.":"Se reiniciará la conexión actual.",[this,path]{model.request(path,{{"generate_qr",true}},"POST",[this](QJsonValue){refreshConnections();});});return;}
    if(action=="wa.disconnect"){view.confirm("Desconectar WhatsApp","¿Eliminar la sesión local vinculada?",[this]{model.request("/api/whatsapp/disconnect",{{"generate_qr",false}},"POST",[this](QJsonValue){refreshConnections();});});return;}
    if(action=="wa.access"){const auto values=settingsData["values"].toObject();view.editForm("Acceso a WhatsApp",{{"allowed_phone_number","Número autorizado",values["allowed_phone_number"].toString()},{"bot_prefix","Prefijo opcional",values["bot_prefix"].toString()}},[this](QJsonObject v){const auto values=settingsData["values"].toObject();v["institutional_email"]=values["institutional_email"];v["google_calendar_id"]=values["google_calendar_id"];model.request("/api/admin/settings",v,"POST",[this](QJsonValue){model.request("/api/whatsapp/restart",{},"POST");});});return;}
    if(action=="chat.summary"){if(selected.isEmpty())return;view.confirm("Preparar resumen","Esta acción utiliza la API y consume tokens.",[this]{model.request("/api/chats/"+selected+"/summary",{},"POST",[this](QJsonValue v){view.editForm("Revisar resumen",{{"context","Contexto",v.toObject()["summary"].toString(),false,true}},[this](QJsonObject values){model.request("/api/chats/"+selected,{},"GET",[this,values](QJsonValue v){auto body=v.toObject();body["context"]=values["context"];model.request("/api/chats/"+selected,body,"PUT");});});});});return;}
    if(action=="chat.import"){if(selected.isEmpty())return;model.request("/api/chats/projects/catalog",{},"GET",[this](QJsonValue v){QHash<QString,QString> choices;for(const auto& value:v.toObject()["chats"].toArray()){auto c=value.toObject();if(c["id"].toString()!=selected)choices[c["title"].toString()+" · "+c["id"].toString().left(6)]=c["id"].toString();}if(choices.isEmpty()){view.showInformation("Importar contexto","Crea otra conversación para importar su contexto.");return;}view.editForm("Importar contexto",{{"source","Conversación","",false,false,choices.keys()}},[this,choices](QJsonObject data){model.request("/api/chats/"+choices[data["source"].toString()],{},"GET",[this](QJsonValue source){const auto imported=source.toObject();view.editForm("Revisar contexto importado",{{"context","Contexto",imported["context"].toString(),false,true}},[this](QJsonObject values){model.request("/api/chats/"+selected,{},"GET",[this,values](QJsonValue v){auto body=v.toObject();body["context"]=(body["context"].toString()+"\n"+values["context"].toString()).left(12000);model.request("/api/chats/"+selected,body,"PUT");});});});});});return;}
    if(action=="tg.configure"){view.editForm("Telegram",{{"token","Token del bot","",true},{"chat_id","Chat ID autorizado",""}},[this](QJsonObject values){values["keep_token"]=values["token"].toString().isEmpty();model.request("/api/telegram/config",values,"POST",[this](QJsonValue){refreshConnections();});});return;}
    if(action=="tg.authorize"||action=="tg.restart"){model.request(action=="tg.authorize"?"/api/telegram/authorize-pending":"/api/telegram/restart",{},"POST",[this](QJsonValue){refreshConnections();});return;}
    if(action=="tg.delete"){remove("Eliminar Telegram","/api/telegram/config");return;}
    if(action=="google.upload"){
        view.chooseFile([this](QString path){QFile file(path);if(!file.open(QIODevice::ReadOnly)||file.size()>50000){view.showError("No se pudo leer el JSON OAuth.");return;}QJsonParseError error;const auto document=QJsonDocument::fromJson(file.readAll(),&error);if(error.error!=QJsonParseError::NoError){view.showError("El JSON no es válido.");return;}model.request("/api/admin/google/credentials",{{"document",document.object()},{"filename",QFileInfo(path).fileName()}},"POST",[this](QJsonValue){refreshConnections();});},"JSON (*.json)");return;
    }
    if(action=="google.connect"){model.request("/api/admin/google/connect",{},"POST",[this](QJsonValue){view.showInformation("Autorizar Google","Completa la autorización en tu navegador.");});return;}
    if(action=="google.disconnect"){view.confirm("Desconectar Google","¿Eliminar la autorización local conservando el JSON?",[this]{model.request("/api/admin/google/disconnect",{},"POST",[this](QJsonValue){refreshConnections();});});return;}
    if(action=="google.delete"){remove("Eliminar Google","/api/admin/google/connection");return;}
    if(action=="google.profile"){const auto values=settingsData["values"].toObject();view.editForm("Perfil Google",{{"institutional_email","Correo",values["institutional_email"].toString()},{"google_calendar_id","Calendario",values["google_calendar_id"].toString("primary")}},[this](QJsonObject data){const auto values=settingsData["values"].toObject();data["allowed_phone_number"]=values["allowed_phone_number"];data["bot_prefix"]=values["bot_prefix"];model.request("/api/admin/settings",data,"POST",[this](QJsonValue){refreshConnections();});});return;}
    if(action=="dutic.configure"){view.editForm("Calendario DUTIC",{{"url","URL iCal privada","",true}},[this](QJsonObject values){configureProfile("dutic_url",values["url"].toString());});return;}
    if(action=="dutic.delete"){remove("Eliminar DUTIC","/api/admin/dutic");return;}
    if(action=="keys.add"){editKey();return;}
    if(action.startsWith("keys.")){if(p["id"].toString().isEmpty()){view.showInformation("Claves API","Selecciona una clave en la tabla.");return;}const auto path="/api/keys/"+p["id"].toString();if(action=="keys.edit")editKey(p);else if(action=="keys.delete")remove("Eliminar clave",path);else if(action=="keys.test")model.request(path+"/test",{},"POST",[this](QJsonValue v){view.showInformation("Comprobación",v.toObject()["message"].toString());commands["keys.refresh"]->execute();});else if(action=="keys.copy")view.confirm("Copiar clave","La clave se copiará al portapapeles. ¿Continuar?",[this,path]{model.request(path+"/reveal",{},"POST",[](QJsonValue v){QApplication::clipboard()->setText(v.toObject()["secret"].toString());});});return;}
    if(action=="models.select"){QStringList models={"Auto"};for(const auto& v:statusData["models"].toObject()["all_models"].toArray())models<<v.toString();view.editForm("Modelo preferido",{{"model","Modelo","Auto",false,false,models}},[this](QJsonObject v){model.request("/model",v,"POST");});return;}
    if(action=="models.usage"){view.showUsage(statusData["models"].toObject()["usage"].toObject());return;}
    if(action=="web.preferences"){model.request("/api/admin/web-generation",{},"GET",[this](QJsonValue v){auto o=v.toObject();view.editForm("Generación mediante IA web",{{"enabled","Permitir",o["enabled"].toBool()?"Sí":"No",false,false,{"No","Sí"}},{"browser","Navegador",o["browser"].toString(),false,false,{"brave","chrome","edge"}}},[this](QJsonObject values){values["enabled"]=values["enabled"]=="Sí";model.request("/api/admin/web-generation",values,"POST");});});return;}
    if(action=="notes.add"){view.editForm("Guardar nota",{{"topic","Tema",""},{"content","Contenido","",false,true},{"tags","Etiquetas",""}},[this](QJsonObject v){model.request("/api/brain/save",v,"POST",[this](QJsonValue){commands["notes.list"]->execute();});});return;}
    if(action=="notes.delete"){remove("Eliminar nota","/api/brain/"+QString::number(p["id"].toInt()));return;}
    if(action=="alerts.add"){view.editForm("Crear automatización",{{"condition_type","Tipo","timer",false,false,{"timer","battery_low","process_finished","dutic_check"}},{"target_value","Tiempo o condición","5m"},{"message","Mensaje",""}},[this](QJsonObject v){model.request("/api/alerts/create",v,"POST",[this](QJsonValue){commands["alerts.list"]->execute();});});return;}
    if(action=="alerts.delete"){remove("Cancelar automatización","/api/alerts/"+QString::number(p["id"].toInt()));return;}
    if(action=="files.list"){view.setFiles(statusData["generated_projects"].toArray());return;}
    if(action=="monitors"){QStringList choices={"0","-1"};for(const auto& m:statusData["monitors"].toObject()["detected"].toArray())choices<<QString::number(m.toObject()["id"].toInt());view.editForm("Monitores (0 automático, -1 panorámica)",{{"mode","Monitor","0",false,false,choices}},[this](QJsonObject v){const int mode=v["mode"].toString().toInt();model.request("/api/monitor/select",{{"mode",mode}},"POST");model.request("/api/monitor/capture",{{"monitor_number",mode}},"POST",[this](QJsonValue v){const auto result=v.toObject();if(!result["ok"].toBool()){view.showError(result["error"].toString());return;}model.image(result["image_url"].toString(),[this](QByteArray image){view.showImage(image);});});});return;}
    if(action=="keys.reveal"){if(p["id"].toString().isEmpty()){view.showInformation("Claves API","Selecciona una clave.");return;}view.confirm("Mostrar clave","La clave se mostrará en esta pantalla.",[this,p]{model.request("/api/keys/"+p["id"].toString()+"/reveal",{},"POST",[this](QJsonValue v){view.showInformation("Clave API",v.toObject()["secret"].toString());});});return;}
    if(action=="files.open"){const auto relative=p["rel_path"].toString();if(!relative.isEmpty())QDesktopServices::openUrl(QUrl("http://127.0.0.1:8000/api/generated-files/download?rel_path="+QString::fromUtf8(QUrl::toPercentEncoding(relative))));return;}
    if(action=="open.link"){const QUrl url(p["url"].toString());if(url.scheme()=="https"||url.scheme()=="http")QDesktopServices::openUrl(url);else if(url.isLocalFile())view.confirm("Abrir archivo","¿Abrir el adjunto con la aplicación predeterminada?",[url]{QDesktopServices::openUrl(url);});return;}
    if(action=="shutdown"){view.confirm("Apagar Haslo","Se detendrán el backend y los conectores de Haslo.",[this]{model.request("/system/shutdown",{},"POST",[](QJsonValue){QApplication::quit();});});return;}
    const QHash<QString,QString> help={
        {"help.wa","En WhatsApp del teléfono abre Dispositivos vinculados → Vincular dispositivo y escanea el QR de Haslo. Configura tu número autorizado en Acceso."},
        {"help.tg","Abre @BotFather en Telegram, usa /newbot y copia el token. Configúralo aquí, envía /start a tu bot y pulsa Autorizar chat."},
        {"help.google","En Google Cloud habilita Classroom, Drive y Calendar API. Configura la pantalla OAuth y los usuarios de prueba. Crea un cliente de escritorio, descarga el JSON y cárgalo aquí. Pulsa Autorizar y acepta los permisos."},
        {"help.dutic","En DUTIC abre Calendario → Exportar calendario. Selecciona Todos los eventos y 60 días recientes y próximos. Pulsa Obtener URL del calendario y pégala aquí. No compartas ese enlace privado."},
        {"privacy","Las claves y los datos permanecen en el equipo. Las consultas se envían al proveedor de IA seleccionado. Las capturas solicitadas pueden enviarse al modelo y a tu canal. Revisa las confirmaciones antes de ejecutar acciones."}
    };if(help.contains(action))view.showInformation("Ayuda de Haslo",help[action]);
}
