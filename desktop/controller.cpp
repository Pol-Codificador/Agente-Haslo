#include "controller.h"
#include <QClipboard>
#include <QDesktopServices>
#include <QFileInfo>
#include <utility>

MainController::MainController(IBackend& m,MainView& v):model(m),view(v){
    view.setDark(QSettings().value("dark",false).toBool());
    selected=QSettings().value("chat").toString();
    commands["connections.refresh"]=std::make_shared<haslo::CallbackCommand>([this]{refreshConnections();});
    commands["keys.refresh"]=std::make_shared<haslo::CallbackCommand>([this]{model.request("/api/keys",{},"GET",[this](QJsonValue v){keyRows=v.toArray();view.setKeys(keyRows);});});
    commands["notes.list"]=std::make_shared<haslo::CallbackCommand>([this]{
        model.request("/api/notebook",{},"GET",[this](QJsonValue v){view.setNotes(v.toArray());});
        model.request("/api/notebook/tasks",{},"GET",[this](QJsonValue v){view.setNotebookTasks(v.toArray());});
    });
    commands["alerts.list"]=std::make_shared<haslo::CallbackCommand>([this]{model.request("/api/routines/status",{},"GET",[this](QJsonValue s){const bool enabled=s.toObject()["config"].toObject()["enabled"].toInt()!=0;model.request("/api/alerts",{},"GET",[this,enabled](QJsonValue v){view.setAlerts(v.toObject()["alerts"].toArray(),enabled);});});});
    connect(&view,&MainView::intent,this,[this](QString a,QJsonObject p){try{dispatch(a,p);}catch(const std::exception& error){view.showError(error.what());}});
    connect(&model,&IBackend::failed,this,[this](const QString& message,const QString& path){
        if(shuttingDown){if(path=="/system/shutdown")view.finishShutdown();return;}
        if(path.startsWith("/api/sync")){QTimer::singleShot(3000,this,[this]{watchChanges();});return;}if(path=="/api/status"){pollPending=false;return;}
        if(path=="/api/notebook?check=1")return;
        if(!notebookDraft.isEmpty()&&(path=="/api/notebook/format"||
            path=="/api/notebook"||path=="/api/notebook/"+notebookDraft["id"].toString())){
            auto draft=std::exchange(notebookDraft,QJsonObject{});
            view.showInformation("Apuntes",message);
            editNote(draft);
            return;
        }
        if(message=="Chat no encontrado"&&(path.startsWith("/api/chats/")||path=="/chat")){
            const bool active=path=="/chat"||path=="/api/chats/"+selected;
            if(!active)return;
            if(task.state()==haslo::TaskState::Running){task.finish(false);view.setSending(false);}
            selected.clear();currentChat={};QSettings().remove("chat");catalogReady=false;
            if(view.activePage()==1)view.showChat({{"title","Nueva conversación"},{"messages",QJsonArray{}}});
            refreshCatalog();if(path=="/chat"&&!outgoingText.isEmpty()){view.setInput(outgoingText);outgoingText.clear();}return;
        }
        if(path=="/chat"&&task.state()==haslo::TaskState::Running){task.finish(false);view.setSending(false);}view.showError(message);});
    connect(&timer,&QTimer::timeout,this,[this]{refresh();});timer.start(7000);QTimer::singleShot(0,this,[this]{watchChanges();});refresh();refreshCatalog();refreshConnections();commands["keys.refresh"]->execute();
}
void MainController::watchChanges(){
    if(shuttingDown)return;
    model.request("/api/sync?after="+syncRevision,{},"GET",[this](QJsonValue v){
        const auto next=v.toObject()["revision"].toString();
        if(!next.isEmpty()&&next!=syncRevision){syncRevision=next;refreshCatalog();refresh();}
        QTimer::singleShot(next.isEmpty()?3000:0,this,[this]{watchChanges();});
    });
}
void MainController::refresh(){
    if(shuttingDown)return;
    model.request("/api/notebook?check=1",{},"GET",[this](QJsonValue v){if(!shuttingDown)checkNotebookReminders(v.toArray());});
    if(!pollPending){pollPending=true;
    model.request("/api/status",{},"GET",[this](QJsonValue v){pollPending=false;statusData=v.toObject();view.setStatus(statusData);});}
    if(view.activePage()==2)refreshMobile();
    if(catalogReady&&view.activePage()==1&&!selected.isEmpty()&&task.state()!=haslo::TaskState::Running){
        const auto id=selected;model.request("/api/chats/"+id,{},"GET",[this,id](QJsonValue v){if(selected!=id||view.activePage()!=1||task.state()==haslo::TaskState::Running)return;const auto chat=v.toObject();if(chat["messages"]!=currentChat["messages"]){currentChat=chat;view.showChat(chat);}});
    }
}
void MainController::refreshCatalog(){
    model.request("/api/chats/projects/catalog",{},"GET",[this](QJsonValue v){
        const auto catalog=v.toObject();const auto chats=catalog["chats"].toArray();
        bool exists=false;for(const auto& row:chats)if(row.toObject()["id"].toString()==selected)exists=true;
        if(!exists){
            selected=chats.isEmpty()?QString{}:chats.first().toObject()["id"].toString();currentChat={};
            if(selected.isEmpty())QSettings().remove("chat");else QSettings().setValue("chat",selected);
            if(view.activePage()==1)view.showChat({{"title","Nueva conversación"},{"messages",QJsonArray{}}});
        }
        catalogReady=true;view.setCatalog(catalog,selected);
        if(!exists&&!selected.isEmpty()&&view.activePage()==1)openChat(selected);
    });
}
void MainController::refreshConnections(){
    refreshMobile();
    model.request("/api/admin/settings",{},"GET",[this](QJsonValue v){settingsData=v.toObject();const auto g=settingsData["google_connection"].toObject();view.setConnection("google",(g["authorized"].toBool()?QString("Autorizado"):QString("Sin autorización"))+"\n"+g["account"].toString()+"\n"+g["credential_file"].toString());view.setConnection("dutic",settingsData["dutic_configured"].toBool()?"Calendario configurado":"Sin configurar");});
}

void MainController::refreshMobile(){
    model.request("/api/mobile/tunnel",{},"GET",[this](QJsonValue v){const auto state=v.toObject();view.setMobileState(state);const auto url=state["url"].toString();if(state["status"]=="connected"&&!url.isEmpty()&&mobilePairUrl!=url){mobilePairUrl=url;dispatch("mobile.pair",{});}if(state["status"]!="connected")mobilePairUrl.clear();});
    model.request("/api/mobile/devices",{},"GET",[this](QJsonValue v){view.setMobileDevices(v.toObject()["devices"].toArray());});
}
void MainController::openChat(const QString& id){
    if(task.state()==haslo::TaskState::Running){view.showInformation("Respuesta en curso","Espera a que termine la respuesta antes de cambiar de conversación.");return;}
    selected=id;QSettings().setValue("chat",id);model.request("/api/chats/"+id,{},"GET",[this,id](QJsonValue v){if(selected!=id)return;currentChat=v.toObject();view.showChat(currentChat);refreshCatalog();});
}
void MainController::send(const QString& text){
    haslo::require(!text.trimmed().isEmpty(),"Escribe un mensaje");
    if(task.state()==haslo::TaskState::Running)return;
    if(!catalogReady){model.request("/api/chats/projects/catalog",{},"GET",[this,text](QJsonValue v){
        const auto catalog=v.toObject();const auto chats=catalog["chats"].toArray();bool exists=false;
        for(const auto& row:chats)if(row.toObject()["id"].toString()==selected)exists=true;
        if(!exists){selected.clear();currentChat={};QSettings().remove("chat");}
        catalogReady=true;view.setCatalog(catalog,selected);send(text);
    });return;}
    if(selected.isEmpty()){model.request("/api/chats",{},"POST",[this,text](QJsonValue v){selected=v.toObject()["id"].toString();QSettings().setValue("chat",selected);send(text);});return;}
    outgoingText=text;task.begin();view.setSending(true);view.setInput("");view.appendMessage("user",text);
    model.request("/chat",{{"message",text},{"sender","haslo-desktop"},{"source","dashboard"},{"chat_id",selected}},"POST",[this](QJsonValue v){if(task.state()==haslo::TaskState::Running)task.finish(true);view.setSending(false);const auto result=v.toObject();view.appendMessage("agent",result["reply"].toString());view.showAttachments(result);view.setLastResponseTime(result["duration_ms"].toInt());const auto chat=result["chat_id"].toString();if(!chat.isEmpty())selected=chat;refreshCatalog();});
}
void MainController::remove(const QString& title,const QString& path){view.confirm(title,"Esta acción elimina los datos seleccionados. ¿Continuar?",[this,path]{model.request(path,{},"DELETE",[this,path](QJsonValue){refreshConnections();refreshCatalog();commands["keys.refresh"]->execute();if(path.startsWith("/api/brain/"))commands["notes.list"]->execute();if(path.startsWith("/api/alerts/"))commands["alerts.list"]->execute();});});}
void MainController::editNote(const QJsonObject& note){
    const QString pattern="yyyy-MM-dd HH:mm";
    const auto asDate=[&](const char* key){
        const auto ms=note[key].toVariant().toLongLong();
        return ms>0?QDateTime::fromMSecsSinceEpoch(ms).toString(pattern):QString();
    };
    const auto date=asDate("date");
    view.editForm("Editar apunte",{
        {"title","Título",note["title"].toString()},
        {"body","Contenido",note["body"].toString(),false,true},
        {"date","Fecha del apunte (AAAA-MM-DD HH:mm)",date.isEmpty()?QDateTime::currentDateTime().toString(pattern):date},
        {"reminder","Fecha del aviso (opcional)",asDate("reminder")},
        {"sound","Sonido del aviso",note["sound"].toBool()?"Sí":"No",false,false,{"No","Sí"}}
    },[this,note,pattern](QJsonObject values){
        haslo::require(!values["body"].toString().trimmed().isEmpty(),"Escribe el contenido del apunte.");
        const auto date=QDateTime::fromString(values["date"].toString(),pattern);
        const auto reminderText=values["reminder"].toString().trimmed();
        const auto reminder=QDateTime::fromString(reminderText,pattern);
        haslo::require(date.isValid()&&(reminderText.isEmpty()||reminder.isValid()),"Usa el formato AAAA-MM-DD HH:mm.");
        const auto action=values.take("action").toString();
        values["date"]=date.toMSecsSinceEpoch();
        values["reminder"]=reminderText.isEmpty()?0:reminder.toMSecsSinceEpoch();
        values["sound"]=!reminderText.isEmpty()&&values["sound"].toString()=="Sí";
        const auto id=note["id"].toString();
        values["id"]=id;
        notebookDraft=values;
        if(action=="Mejorar con IA"){
            model.request("/api/notebook/format",{{"body",values["body"]}},"POST",[this,values](QJsonValue result)mutable{
                notebookDraft={};
                values["body"]=result.toObject()["body"];
                editNote(values);
            });
            return;
        }
        model.request(id.isEmpty()?"/api/notebook":"/api/notebook/"+id,values,id.isEmpty()?"POST":"PUT",
            [this](QJsonValue){notebookDraft={};commands["notes.list"]->execute();});
    },"Mejorar con IA");
}

void MainController::checkNotebookReminders(const QJsonArray& entries){
    const auto now=QDateTime::currentMSecsSinceEpoch();
    QSettings settings;
    for(const auto& value:entries){
        const auto note=value.toObject();
        const auto due=note["reminder"].toVariant().toLongLong();
        const auto key="notebook-reminders/"+note["id"].toString();
        if(due<=0||due>now||settings.value(key).toLongLong()==due)continue;
        settings.setValue(key,due);
        if(note["sound"].toBool())QApplication::beep();
        view.showInformation("Recordatorio de Haslo",note["title"].toString()+"\n\n"+note["body"].toString());
    }
}

void MainController::configureProfile(const QString& extra,const QString& value){
    const auto values=settingsData["values"].toObject();
    QJsonObject payload={{"institutional_email",values["institutional_email"]},{"google_calendar_id",values["google_calendar_id"]}};
    if(!extra.isEmpty())payload[extra]=value;
    model.request("/api/admin/settings",payload,"POST",[this](QJsonValue){refreshConnections();});
}
void MainController::editKey(const QJsonObject& row){
    view.editForm(row.isEmpty()?"Agregar clave API":"Editar clave API",{{"label","Nombre",row["label"].toString()},{"provider","Proveedor",row["provider"].toString("gemini"),false,false,{"gemini","glm"}},{"secret","Clave (vacío conserva la actual)","",true}},[this,row](QJsonObject values){haslo::require(!values["label"].toString().trimmed().isEmpty(),"La clave necesita un nombre");model.request("/api/keys"+(row.isEmpty()?QString{}:"/"+row["id"].toString()),values,row.isEmpty()?"POST":"PUT",[this](QJsonValue){commands["keys.refresh"]->execute();});});
}
void MainController::dispatch(const QString& action,const QJsonObject& p){
    if(shuttingDown)return;
    if(commands.contains(action)){commands[action]->execute();return;}

    if(action=="mobile.start"){model.request("/api/mobile/tunnel/start",{},"POST",[this](QJsonValue v){view.setMobileState(v.toObject());refreshMobile();});return;}
    if(action=="mobile.stop"){view.confirm("Desconectar Haslo Móvil","Se cerrará el enlace de todos los teléfonos. Los dispositivos vinculados podrán reconectarse cuando compartas el nuevo enlace; revoca su acceso si deseas eliminarlos.",[this]{model.request("/api/mobile/tunnel/stop",{},"POST",[this](QJsonValue v){mobilePairUrl.clear();view.setMobileState(v.toObject());});});return;}
    if(action=="mobile.refresh"){refreshMobile();return;}
    if(action=="mobile.pair"){model.request("/api/mobile/tunnel",{},"GET",[this](QJsonValue v){if(v.toObject()["status"]!="connected"){view.showInformation("Haslo Móvil","Inicia primero la conexión y espera a que esté activa.");return;}model.request("/api/mobile/pair/start",{},"POST",[this](QJsonValue v){view.setMobilePairing(v.toObject());model.image("/api/mobile/pair/qr",[this](QByteArray bytes){view.setMobileQr(bytes);});});});return;}
    if(action=="mobile.revoke"){view.confirm("Revocar teléfono","Este teléfono perderá el acceso y tendrá que escanear otro QR para volver a conectarse.",[this,p]{model.request("/api/mobile/devices/"+QString::fromUtf8(QUrl::toPercentEncoding(p["id"].toString())),{},"DELETE",[this](QJsonValue){refreshMobile();});});return;}
    if(action=="chat.image"){const auto path=p["path"].toString();if(path.isEmpty())return;model.image("/api/chat-image?path="+QString::fromUtf8(QUrl::toPercentEncoding(path)),[this](QByteArray bytes){view.showImage(bytes);});return;}
    if(action=="help.mobile"){view.showInformation("Conectar Haslo Android","1. Pulsa Iniciar conexión y espera el QR.\n2. Abre Conexión en Haslo Android.\n3. Pulsa Escanear QR y apunta a esta pantalla.\n4. El teléfono se vincula sin abrir el navegador.\n\nAmbos equipos necesitan Internet. El enlace cambia al reiniciar el túnel. Usa Desconectar para cerrarlo o Revocar acceso para eliminar un teléfono.");return;}
    if(action=="navigate"){const int index=p["index"].toInt();if(index==1){if(selected.isEmpty())dispatch("chat.create",{});else openChat(selected);}if(index==2)refreshConnections();if(index==3)commands["keys.refresh"]->execute();if(index==4)commands["notes.list"]->execute();return;}
    if(action=="theme"){QSettings().setValue("dark",p["dark"].toBool());return;}
    if(action=="chat.open"){openChat(p["id"].toString());return;}
    if(action=="chat.send"){send(p["text"].toString());return;}
    if(action=="chat.create"){QJsonObject body;if(!p["project_id"].toString().isEmpty())body["project_id"]=p["project_id"];model.request("/api/chats",body,"POST",[this](QJsonValue v){openChat(v.toObject()["id"].toString());});return;}
    if(action=="project.create"){view.editForm("Nuevo proyecto",{{"title","Nombre",""}},[this](QJsonObject data){model.request("/api/chats/projects/create",data,"POST",[this](QJsonValue v){openChat(v.toObject()["chat_id"].toString());});});return;}
    if(action=="project.rename"||action=="chat.rename"){
        const bool project=action.startsWith("project");const auto id=p["id"].toString();view.editForm("Renombrar",{{"title","Nombre",p["title"].toString()}},[this,project,id](QJsonObject values){if(project)model.request("/api/chats/projects/"+id,values,"PUT",[this](QJsonValue){refreshCatalog();});else model.request("/api/chats/"+id,{},"GET",[this,id,values](QJsonValue v){auto body=v.toObject();body["title"]=values["title"];model.request("/api/chats/"+id,body,"PUT",[this,id](QJsonValue){openChat(id);});});});return;
    }
    if(action=="project.delete"||action=="chat.delete"){const auto path="/api/chats/"+(action.startsWith("project")?QString("projects/"):QString{})+p["id"].toString();view.confirm("Eliminar","Se eliminará el historial. Los archivos del proyecto se conservarán.",[this,path]{model.request(path,{},"DELETE",[this](QJsonValue){selected.clear();QSettings().remove("chat");currentChat={};view.showChat({{"title","Selecciona una conversación"}});refreshCatalog();});});return;}
    if(action=="chat.context"){
        if(selected.isEmpty())return;
        model.request("/api/chats/"+selected,{},"GET",[this](QJsonValue v){auto chat=v.toObject();view.editForm("Contexto y ahorro de tokens",{{"title","Nombre",chat["title"].toString()},{"context","Contexto guardado",chat["context"].toString(),false,true},{"turns","Intercambios recientes",QString::number(chat["turns"].toInt()),false,false,{"0","2","4","8","20"}}},[this,chat](QJsonObject values)mutable{values["turns"]=values["turns"].toString().toInt();values["project_id"]=chat["project_id"];model.request("/api/chats/"+selected,values,"PUT",[this](QJsonValue){openChat(selected);});});});return;
    }
    if(action=="chat.summary"){if(selected.isEmpty())return;view.confirm("Preparar resumen","Esta acción utiliza la API y consume tokens.",[this]{model.request("/api/chats/"+selected+"/summary",{},"POST",[this](QJsonValue v){view.editForm("Revisar resumen",{{"context","Contexto",v.toObject()["summary"].toString(),false,true}},[this](QJsonObject values){model.request("/api/chats/"+selected,{},"GET",[this,values](QJsonValue v){auto body=v.toObject();body["context"]=values["context"];model.request("/api/chats/"+selected,body,"PUT");});});});});return;}
    if(action=="chat.import"){if(selected.isEmpty())return;model.request("/api/chats/projects/catalog",{},"GET",[this](QJsonValue v){QHash<QString,QString> choices;for(const auto& value:v.toObject()["chats"].toArray()){auto c=value.toObject();if(c["id"].toString()!=selected)choices[c["title"].toString()+" · "+c["id"].toString().left(6)]=c["id"].toString();}if(choices.isEmpty()){view.showInformation("Importar contexto","Crea otra conversación para importar su contexto.");return;}view.editForm("Importar contexto",{{"source","Conversación","",false,false,choices.keys()}},[this,choices](QJsonObject data){model.request("/api/chats/"+choices[data["source"].toString()],{},"GET",[this](QJsonValue source){const auto imported=source.toObject();view.editForm("Revisar contexto importado",{{"context","Contexto",imported["context"].toString(),false,true}},[this](QJsonObject values){model.request("/api/chats/"+selected,{},"GET",[this,values](QJsonValue v){auto body=v.toObject();body["context"]=(body["context"].toString()+"\n"+values["context"].toString()).left(12000);model.request("/api/chats/"+selected,body,"PUT");});});});});});return;}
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
    if(action=="notes.add"||action=="notes.edit"){editNote(p);return;}
    if(action=="notes.delete"){
        view.confirm("Eliminar apunte","¿Quieres eliminar este apunte y su aviso?",[this,p]{
            model.request("/api/notebook/"+p["id"].toString(),{},"DELETE",[this](QJsonValue){commands["notes.list"]->execute();});
        });
        return;
    }
    if(action=="alerts.add"){view.editForm("Crear automatización",{{"condition_type","Tipo","timer",false,false,{"timer","battery_low","process_finished","dutic_check"}},{"target_value","Tiempo o condición","5m"},{"message","Mensaje",""}},[this](QJsonObject v){model.request("/api/alerts/create",v,"POST",[this](QJsonValue){commands["alerts.list"]->execute();});});return;}
    if(action=="alerts.delete"){remove("Cancelar automatización","/api/alerts/"+QString::number(p["id"].toInt()));return;}
    if(action=="routines.run"){model.request("/api/routines/run",{},"POST",[this](QJsonValue v){const auto r=v.toObject()["result"].toObject();view.showInformation("Piloto Académico",r["summary"].toString("Rutina ejecutada."));commands["alerts.list"]->execute();});return;}
    if(action=="routines.toggle"){model.request("/api/routines/config",{{"enabled",p["enabled"].toBool()}},"POST",[this](QJsonValue){commands["alerts.list"]->execute();});return;}
    if(action=="routines.prepare"){model.request("/api/routines/prepare-workspace",{{"task_id",p["task_id"].toInt()}},"POST",[this](QJsonValue v){view.showInformation("Espacio de trabajo abierto",v.toObject()["workspace_dir"].toString());});return;}
    if(action=="routines.plan"){model.request("/api/routines/tasks/"+QString::number(p["task_id"].toInt())+"/plan",{},"GET",[this](QJsonValue v){view.showTaskPlan(v.toObject());});return;}
    if(action=="files.list"){view.setFiles(statusData["generated_projects"].toArray());return;}
    if(action=="monitors"){QStringList choices={"0","-1"};for(const auto& m:statusData["monitors"].toObject()["detected"].toArray())choices<<QString::number(m.toObject()["id"].toInt());view.editForm("Monitores (0 automático, -1 panorámica)",{{"mode","Monitor","0",false,false,choices}},[this](QJsonObject v){const int mode=v["mode"].toString().toInt();model.request("/api/monitor/select",{{"mode",mode}},"POST");model.request("/api/monitor/capture",{{"monitor_number",mode}},"POST",[this](QJsonValue v){const auto result=v.toObject();if(!result["ok"].toBool()){view.showError(result["error"].toString());return;}model.image(result["image_url"].toString(),[this](QByteArray image){view.showImage(image);});});});return;}
    if(action=="keys.reveal"){if(p["id"].toString().isEmpty()){view.showInformation("Claves API","Selecciona una clave.");return;}view.confirm("Mostrar clave","La clave se mostrará en esta pantalla.",[this,p]{model.request("/api/keys/"+p["id"].toString()+"/reveal",{},"POST",[this](QJsonValue v){view.showInformation("Clave API",v.toObject()["secret"].toString());});});return;}
    if(action=="files.open"){const auto relative=p["rel_path"].toString();if(!relative.isEmpty())QDesktopServices::openUrl(QUrl("http://127.0.0.1:8000/api/generated-files/download?rel_path="+QString::fromUtf8(QUrl::toPercentEncoding(relative))));return;}
    if(action=="open.link"){const QUrl url(p["url"].toString());if(url.scheme()=="https"||url.scheme()=="http")QDesktopServices::openUrl(url);else if(url.isLocalFile())view.confirm("Abrir archivo","¿Abrir el adjunto con la aplicación predeterminada?",[url]{QDesktopServices::openUrl(url);});return;}
    if(action=="shutdown"){
        view.confirm("Cerrar y apagar Haslo","¿Realmente quieres cerrar Haslo?\n\nTambién se apagará el servidor, se cerrará el enlace móvil y los teléfonos dejarán de conectarse a esta PC.",[this]{
            if(shuttingDown)return;
            shuttingDown=true;
            timer.stop();
            QTimer::singleShot(5000,this,[this]{view.finishShutdown();});
            model.request("/system/shutdown",{},"POST",[this](QJsonValue){view.finishShutdown();});
        });
        return;
    }
    const QHash<QString,QString> help={
        {"help.google","En Google Cloud habilita Classroom, Drive y Calendar API. Configura la pantalla OAuth y los usuarios de prueba. Crea un cliente de escritorio, descarga el JSON y cárgalo aquí. Pulsa Autorizar y acepta los permisos."},
        {"help.dutic","En DUTIC abre Calendario → Exportar calendario. Selecciona Todos los eventos y 60 días recientes y próximos. Pulsa Obtener URL del calendario y pégala aquí. No compartas ese enlace privado."},
        {"privacy","Las claves y los datos permanecen en el equipo. Las consultas se envían al proveedor de IA seleccionado. Las capturas solicitadas pueden enviarse al modelo y a tu canal. Revisa las confirmaciones antes de ejecutar acciones."}
    };if(help.contains(action))view.showInformation("Ayuda de Haslo",help[action]);
}
