#include "view.h"
#include "model.h"
#include "controller.h"
#include "audit.h"
#include "chat_markdown.h"
#include <QtTest>
#include <QTemporaryDir>
#include <future>
#include <QTcpServer>
#include <QTcpSocket>

class FakeBackend final:public IBackend {
public:
    QJsonObject lastChat;
    QString lastImagePath;
    bool failShutdown=false;
    void request(QString path,QJsonObject body={},QByteArray method="GET",Callback callback={}) override {
        Q_UNUSED(method);
        if(path=="/system/shutdown"&&failShutdown){
            emit failed("No se pudo completar la operación (0).",path);
            return;
        }
        QJsonValue result=QJsonObject{};
        if(path=="/api/keys")result=QJsonArray{};
        if(path=="/api/chats/projects/catalog")result=QJsonObject{{"projects",QJsonArray{}},{"chats",QJsonArray{QJsonObject{{"id","persistent"},{"title","Prueba"}}}}};
        if(path=="/api/chats/persistent")result=QJsonObject{{"id","persistent"},{"title","Prueba"},{"messages",QJsonArray{}}};
        if(path=="/chat"){lastChat=body;result=QJsonObject{{"reply","Respuesta de prueba"},{"chat_id","persistent"}};}
        if(callback)callback(result);
        emit requestFinished();
    }
    void image(QString path,std::function<void(QByteArray)>) override{lastImagePath=path;}
};

class HasloTests final:public QObject {
    Q_OBJECT
private slots:
    void initTestCase(){
        QApplication::setStyle("Fusion");
        QCoreApplication::setOrganizationName("HasloTests");QCoreApplication::setApplicationName("Isolated");
        QSettings::setDefaultFormat(QSettings::IniFormat);
        QSettings::setPath(QSettings::IniFormat,QSettings::UserScope,QDir::tempPath()+"/haslo-test-settings");
        QSettings().clear();
    }
    void closesWhenShutdownConnectionDrops(){
        FakeBackend backend;
        backend.failShutdown=true;
        MainView view;
        MainController controller(backend,view);
        view.show();
        view.close();
        auto* dialog=view.findChild<QMessageBox*>();
        QVERIFY(dialog);
        dialog->button(QMessageBox::Yes)->click();
        QVERIFY(!view.isVisible());
    }
    void contracts(){
        haslo::ChatTask task;QVERIFY_EXCEPTION_THROWN(task.finish(true),std::invalid_argument);
        task.begin();QVERIFY_EXCEPTION_THROWN(task.begin(),std::invalid_argument);task.finish(true);
        QCOMPARE(task.state(),haslo::TaskState::Completed);QVERIFY(task.clone()!=nullptr);
    }
    void usage(){const haslo::TokenUsage a{20,10},b{5,2};QCOMPARE((a+b).total(),qint64(37));}
    void persistenceAndConcurrency(){
        QTemporaryDir directory;haslo::JsonRepository<haslo::Tool> repository(directory.filePath("catalog.json"));
        const auto tools=haslo::defaultTools();repository.save(tools);QCOMPARE(repository.load().size(),tools.size());
        auto one=std::async(std::launch::async,[&]{for(int i=0;i<30;++i)repository.save(tools);});
        auto two=std::async(std::launch::async,[&]{for(int i=0;i<30;++i)if(repository.load().size()!=tools.size())throw std::runtime_error("inconsistencia");});
        one.get();two.get();QCOMPARE(repository.load().front().id,QString("classroom"));
    }
    void staticContracts(){
        static_assert(haslo::Persistable<haslo::Tool>);
        static_assert(!haslo::Persistable<QString>);
        std::unique_ptr<haslo::ProviderProfile> provider=std::make_unique<haslo::LocalProviderProfile>();
        std::unique_ptr<haslo::ProviderProfile> copy(provider->copy());QVERIFY(copy!=nullptr);
        int count=0;haslo::CallbackCommand command([&]{++count;});command.execute();QCOMPARE(count,1);
    }
    void notebookShowsOnlyNotesOfSelectedDay(){
        MainView view;
        auto* calendar=view.findChild<QCalendarWidget*>();
        QVERIFY(calendar);
        QTableWidget* notes=nullptr;
        for(auto* table:view.findChildren<QTableWidget*>()){
            if(table->columnCount()==4&&table->horizontalHeaderItem(0)->text()=="Título")
                notes=table;
        }
        QVERIFY(notes);
        const QDate first(2026,12,1);
        const QDate last(2026,12,31);
        const auto row=[](const QString& title,const QDate& day){
            return QJsonObject{{"title",title},{"date",QDateTime(day,QTime(12,0)).toMSecsSinceEpoch()}};
        };
        view.setNotes({row("Primero",first),row("Último",last)});
        calendar->setSelectedDate(last);
        QCOMPARE(notes->rowCount(),1);
        QCOMPARE(notes->item(0,0)->text(),QString("Último"));
        calendar->setSelectedDate(first);
        QCOMPARE(notes->rowCount(),1);
        QCOMPARE(notes->item(0,0)->text(),QString("Primero"));
        view.resize(1250,820);
        view.setDark(true);
        view.showPage(4);
        view.show();
        QVERIFY(view.grab().save("haslo-notebook.png"));
    }
    void viewAndNavigation(){
        MainView view;view.resize(1500,940);view.show();
        view.setCatalog({{"projects",QJsonArray{QJsonObject{{"id","project-demo"},{"title","Portal académico"}}}},{"chats",QJsonArray{QJsonObject{{"id","chat-demo"},{"title","Planificación del proyecto"},{"project_id","project-demo"}},QJsonObject{{"id","free-demo"},{"title","Consulta de tareas"}}}}},"chat-demo");
        view.setStatus({{"telemetry",QJsonObject{{"cpu_percent",12},{"ram_percent",48}}}});
        QSignalSpy intentions(&view,&MainView::intent);
        auto buttons=view.findChildren<QPushButton*>();QPushButton* chats=nullptr;
        for(auto* b:buttons)if(b->text().contains("Chats"))chats=b;
        QVERIFY(chats);QTest::mouseClick(chats,Qt::LeftButton);QVERIFY(!intentions.isEmpty());
        view.showChat({{"title","Chat de prueba"},{"messages",QJsonArray{}}});view.setSending(true);view.setSending(false);
        view.setConnection("google","Autorizado");view.setConnection("dutic","Calendario configurado");view.setConnection("mobile","stopped");
        view.showPage(2);
        QTest::qWait(100);QVERIFY(view.grab().save("haslo-ui.png"));view.setDark(true);QVERIFY(view.grab().save("haslo-dark.png"));
    }
    void chatPresentation(){
        MainView view;view.resize(1500,940);view.show();
        view.showChat({{"title","Planificación del proyecto"},{"messages",QJsonArray{
            QJsonObject{{"role","user"},{"content","Ayúdame a organizar las tareas del proyecto para esta semana."}},
            QJsonObject{{"role","agent"},{"content","## Plan de trabajo\nPodemos avanzar en **tres pasos**:\n\n- Revisar los requisitos.\n- Preparar el diseño de la interfaz.\n- Comprobar los flujos de conversación.\n\nCada chat mantendrá su propio contexto."}},
            QJsonObject{{"role","user"},{"content","Perfecto. También quiero guardar los acuerdos del equipo."}},
            QJsonObject{{"role","agent"},{"content","Puedes conservarlos en el contexto del proyecto o en Memoria. Dime qué acuerdos quieres registrar."}}
        }}});
        view.showAttachments({{"files",QJsonArray{"C:/demo/plan-semanal.pdf"}}});
        QTest::qWait(100);
        QCOMPARE(view.findChildren<QFrame*>("userBubble").size(),2);
        QCOMPARE(view.findChildren<QFrame*>("assistantBubble").size(),2);
        QVERIFY(view.grab().save("haslo-chat.png"));view.setDark(true);QVERIFY(view.grab().save("haslo-chat-dark.png"));
        view.setDark(false);view.showChat({{"title","Nuevo chat"},{"messages",QJsonArray{}}});QVERIFY(view.grab().save("haslo-chat-empty.png"));
        view.showPage(2);QVERIFY(view.grab().save("haslo-connections.png"));view.showPage(3);QVERIFY(view.grab().save("haslo-settings.png"));
    }
    void homeAndKeyActions(){
        MainView view;view.resize(1500,980);view.show();view.showPage(0);
        view.setStatus({{"telemetry",QJsonObject{{"cpu_percent",12},{"ram_percent",48}}},{"workers",QJsonObject{{"active_count",2}}},{"activity",QJsonArray{QJsonObject{{"title","Proyecto guardado"},{"detail","Tu conversación conserva el contexto del proyecto."}},QJsonObject{{"title","Calendario consultado"},{"detail","Consulta completada desde tu chat."}}}}});
        QCOMPARE(view.findChild<QLabel*>("homeTasks")->text(),QString("2"));
        QTest::qWait(100);QVERIFY(view.grab().save("haslo-home.png"));view.setDark(true);QVERIFY(view.grab().save("haslo-home-dark.png"));view.setDark(false);
        const QJsonObject row{{"id","sample"},{"label","Mi clave de Gemini"},{"provider","gemini"},{"suffix","1234"},{"status","working"},{"models",QJsonArray{"example-a","example-b"}}};
        view.setKeys({row,QJsonObject{{"id","second"},{"label","Programación"},{"provider","glm"},{"status","untested"}}});view.showPage(3);
        auto* table=view.findChild<QTableWidget*>("apiKeys");QVERIFY(table);QCOMPARE(table->item(0,4)->text(),QString("2"));QCOMPARE(table->item(0,0)->data(Qt::UserRole).toJsonObject()["provider"].toString(),QString("gemini"));
        QSignalSpy intents(&view,&MainView::intent);auto buttons=table->cellWidget(0,5)->findChildren<QPushButton*>();for(auto* b:buttons)if(b->text()=="Comprobar")QTest::mouseClick(b,Qt::LeftButton);
        QCOMPARE(intents.count(),1);QCOMPARE(intents.front()[0].toString(),QString("keys.test"));QCOMPARE(intents.front()[1].toJsonObject()["id"].toString(),QString("sample"));
        QTest::qWait(100);QVERIFY(view.grab().save("haslo-settings.png"));view.setDark(true);QVERIFY(view.grab().save("haslo-settings-dark.png"));
        QVERIFY(!QPixmap(":/haslo/symbol.png").isNull());
    }
    void mobileConnectionAndShutdown(){
        MainView view;view.resize(1500,1000);view.show();view.showPage(2);
        auto* connections=view.findChild<QTabWidget*>();
        for(auto* tabs:view.findChildren<QTabWidget*>())for(int i=0;i<tabs->count();++i)if(tabs->tabText(i)=="Haslo Móvil"){connections=tabs;tabs->setCurrentIndex(i);}
        QVERIFY(connections);view.setMobileState({{"status","connected"},{"detail","Conexión activa"},{"url","https://sample.trycloudflare.com"}});
        view.setMobilePairing({{"pair_code","HSL-0123456789ABCDEF"},{"suggested_urls",QJsonArray{"https://sample.trycloudflare.com"}}});
        view.setMobileDevices({QJsonObject{{"id","phone-1"},{"name","Mi teléfono"},{"last_seen","2026-12-04 20:00"}}});
        QSignalSpy intents(&view,&MainView::intent);for(auto* b:view.findChildren<QPushButton*>())if(b->text()=="Revocar acceso")QTest::mouseClick(b,Qt::LeftButton);
        QCOMPARE(intents.last()[0].toString(),QString("mobile.revoke"));QTest::qWait(100);QVERIFY(view.grab().save("haslo-mobile.png"));
        FakeBackend backend;MainController controller(backend,view);view.close();QTest::qWait(50);auto* dialog=view.findChild<QMessageBox*>();QVERIFY(dialog);QVERIFY(dialog->text().contains("servidor"));QCOMPARE(dialog->button(QMessageBox::Yes)->text(),QString("Cerrar y apagar"));QTest::mouseClick(dialog->button(QMessageBox::Cancel),Qt::LeftButton);QVERIFY(view.isVisible());
    }
    void invalidTransportPath(){
        BackendModel model;QSignalSpy errors(&model,&BackendModel::failed);
        model.request("https://example.test");QCOMPARE(errors.count(),1);
        model.request("//example.test/steal");QCOMPARE(errors.count(),2);
    }
    void rejectsRemoteBackend(){
        QVERIFY_EXCEPTION_THROWN(BackendModel(nullptr,QUrl("http://example.test")),std::invalid_argument);
    }
    void httpObjectsArraysAndErrors(){
        QTcpServer server;QVERIFY(server.listen(QHostAddress::LocalHost,0));
        int calls=0;
        connect(&server,&QTcpServer::newConnection,this,[&]{
            auto* socket=server.nextPendingConnection();
            connect(socket,&QTcpSocket::readyRead,socket,[&,socket]{
                socket->readAll();const auto index=calls++;
                const QByteArray body=index==0?"{\"ok\":true}":index==1?"[{\"id\":\"one\"}]":"{\"detail\":\"No autorizado\"}";
                const QByteArray status=index==2?"403 Forbidden":"200 OK";
                socket->write("HTTP/1.1 "+status+"\r\nContent-Type: application/json\r\nContent-Length: "+QByteArray::number(body.size())+"\r\nConnection: close\r\n\r\n"+body);socket->disconnectFromHost();
            });connect(socket,&QTcpSocket::disconnected,socket,&QTcpSocket::deleteLater);
        });
        BackendModel model(nullptr,QUrl("http://127.0.0.1:"+QString::number(server.serverPort())));
        bool object=false,array=false;QSignalSpy errors(&model,&BackendModel::failed);
        model.request("/health",{},"GET",[&](QJsonValue value){object=value.toObject()["ok"].toBool();});QTRY_VERIFY(object);
        model.request("/keys",{},"GET",[&](QJsonValue value){array=value.toArray().size()==1;});QTRY_VERIFY(array);
        model.request("/forbidden");QTRY_COMPARE(errors.count(),1);QCOMPARE(errors.first().first().toString(),QString("No autorizado"));
    }
    void controllerUsesPersistentChat(){
        FakeBackend backend;MainView view;MainController controller(backend,view);
        emit view.intent("chat.open",{{"id","persistent"}});
        emit view.intent("chat.send",{{"text","Hola Haslo"}});
        QCOMPARE(backend.lastChat["chat_id"].toString(),QString("persistent"));
        QCOMPARE(backend.lastChat["source"].toString(),QString("dashboard"));
        QCOMPARE(backend.lastChat["message"].toString(),QString("Hola Haslo"));
    }
    void missingChatRecoversWithoutRepeatedDialogs(){
        QSettings().setValue("chat","deleted-chat");
        FakeBackend backend;MainView view;MainController controller(backend,view);
        QCOMPARE(QSettings().value("chat").toString(),QString("persistent"));
        emit view.intent("chat.open",{{"id","persistent"}});
        emit backend.failed("Chat no encontrado","/api/chats/persistent");
        QCOMPARE(view.findChildren<QMessageBox*>().size(),0);
        QCOMPARE(QSettings().value("chat").toString(),QString("persistent"));
        emit view.intent("chat.send",{{"text","Hola"}});
        QCOMPARE(backend.lastChat["chat_id"].toString(),QString("persistent"));
        emit backend.failed("Chat no encontrado","/api/chats/deleted-chat");
        QCOMPARE(view.findChildren<QMessageBox*>().size(),0);
        QSettings().remove("chat");
    }
    void markdownPreservesFormattingAndCode(){
        QTextDocument doc;doc.setHtml(haslo::richChatText("**Negrita** y <u>Subrayado</u>"));
        QVERIFY(doc.find("Negrita").charFormat().fontWeight()>=QFont::Bold);
        QVERIFY(doc.find("Subrayado").charFormat().fontUnderline());
        MainView view;view.showChat({{"title","Formato"},{"messages",QJsonArray{QJsonObject{{"role","agent"},{"content","Texto **claro**\n\n```python\nprint('<u>literal</u>')\n```"}}}}});
        auto* code=view.findChild<QLabel*>("codeText");QVERIFY(code);QVERIFY(code->text().contains("<u>literal</u>"));
    }
    void imageAttachmentOpensThroughAuthenticatedBackend(){
        FakeBackend backend;MainView view;MainController controller(backend,view);
        view.appendMessage("agent","Captura lista");
        view.showAttachments({{"images",QJsonArray{"C:/Haslo/temp/captura 1.png"}}});
        auto* button=view.findChild<QPushButton*>("attachment");QVERIFY(button);
        button->click();
        QVERIFY(backend.lastImagePath.startsWith("/api/chat-image?path="));
        QVERIFY(backend.lastImagePath.contains("captura%201.png"));
    }
    void auditDecorator(){
        AuditedBackend backend(std::make_unique<FakeBackend>());
        QSignalSpy observations(&backend,&IBackend::observed);
        bool called=false;backend.request("/health",{},"GET",[&](QJsonValue){called=true;});
        QVERIFY(called);QCOMPARE(observations.count(),1);
        QCOMPARE(observations.first().first().toString(),QString("/health"));
    }
};
QTEST_MAIN(HasloTests)
#include "tests.moc"
