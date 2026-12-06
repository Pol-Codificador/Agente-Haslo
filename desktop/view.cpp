#include "view.h"
#include "chat_markdown.h"
#include <QJsonDocument>
#include <QScrollBar>
#include <QTextBrowser>

namespace {
QDate entryDate(const QJsonObject& entry,const char* field){
    const auto epoch=entry[field].toVariant().toLongLong();
    return epoch>0?QDateTime::fromMSecsSinceEpoch(epoch).date():QDate();
}

class NotebookCalendar final:public QCalendarWidget {
public:
    QHash<QDate,int> notes, pending;
    void setCounts(const QJsonArray& entries,const QJsonArray& tasks){
        notes.clear();
        pending.clear();
        for(const auto& value:entries){
            const auto note=value.toObject();
            ++notes[entryDate(note,"date")];
            if(const auto due=entryDate(note,"reminder");due.isValid())++pending[due];
        }
        for(const auto& task:tasks)++pending[entryDate(task.toObject(),"due")];
        updateCells();
    }
protected:
    void paintCell(QPainter* painter,const QRect& rect,QDate date) const override{
        painter->save();
        const bool inMonth=date.month()==monthShown()&&date.year()==yearShown();
        const bool selected=date==selectedDate();
        const bool today=date==QDate::currentDate();
        painter->fillRect(rect,QColor("#ffffff"));
        painter->setPen(Qt::NoPen);
        if(selected||today){
            painter->setBrush(QColor(selected?"#dce9ff":"#f0f5ff"));
            painter->drawRoundedRect(rect.adjusted(2,1,-2,-1),6,6);
        }
        if(!inMonth){painter->restore();return;}
        painter->setPen(QColor(selected||today?"#184b9c":"#192943"));
        auto font=painter->font();
        font.setBold(selected||today);
        painter->setFont(font);
        const bool hasCounts=notes.value(date)>0||pending.value(date)>0;
        painter->drawText(hasCounts?rect.adjusted(5,2,0,-11):rect,hasCounts?
            Qt::AlignLeft|Qt::AlignVCenter:Qt::AlignCenter,QString::number(date.day()));
        const auto badge=[&](int count,int right,const QColor& color){
            if(count<=0)return;
            const auto label=QString::number(count);
            const int width=qMax(19,painter->fontMetrics().horizontalAdvance(label)+8);
            const QRect box(right-width,rect.bottom()-17,width,16);
            painter->setPen(Qt::NoPen);
            painter->setBrush(color);
            painter->drawRoundedRect(box,5,5);
            painter->setPen(Qt::white);
            painter->drawText(box,Qt::AlignCenter,label);
        };
        badge(notes.value(date),rect.left()+rect.width()/2,QColor("#16794b"));
        badge(pending.value(date),rect.right()-3,QColor("#aa4a0b"));
        painter->restore();
    }
};

QString alertTypeLabel(const QString& value){
    static const QHash<QString,QString> labels={
        {"timer","Temporizador"},{"battery_low","Batería baja"},
        {"process_finished","Al terminar un programa"},{"dutic_check","Revisar DUTIC"}
    };
    return labels.value(value,value);
}

QPixmap lineIcon(const QString& requested,const QColor& color=QColor("#0865ed")){
    QString name=requested;
    if(name.contains("classroom"))name=name.contains("download")?"materials":"classroom";
    else if(name.contains("dutic"))name="dutic";
    else if(name.contains("calendar"))name="calendar";
    else if(name.contains("alert"))name="study";
    else if(name.contains("download"))name="materials";
    QPixmap pixmap(32,32);pixmap.fill(Qt::transparent);QPainter p(&pixmap);p.setRenderHint(QPainter::Antialiasing);p.setPen(QPen(color,2,Qt::SolidLine,Qt::RoundCap,Qt::RoundJoin));
    if(name=="classroom"){p.drawPolygon(QPolygonF{{3,12},{16,5},{29,12},{16,19}});p.drawLine(7,15,7,23);p.drawLine(7,23,16,27);p.drawLine(16,27,25,23);p.drawLine(25,23,25,15);}
    else if(name=="dutic"||name=="calendar"){p.drawRoundedRect(QRectF(5,7,22,21),3,3);p.drawLine(5,14,27,14);p.drawLine(11,4,11,10);p.drawLine(21,4,21,10);}
    else if(name=="materials"){p.drawLine(16,3,16,21);p.drawLine(10,15,16,21);p.drawLine(22,15,16,21);p.drawLine(5,24,5,28);p.drawLine(5,28,27,28);p.drawLine(27,28,27,24);}
    else if(name=="study"){p.drawEllipse(QRectF(5,5,22,22));p.drawLine(16,10,16,17);p.drawLine(16,17,22,17);}
    else if(name=="home"){p.drawPolyline(QPolygonF{{3,15},{16,4},{29,15}});p.drawRect(QRectF(7,15,18,13));}
    else if(name=="chat"){p.drawRoundedRect(QRectF(4,5,24,18),3,3);p.drawLine(8,23,8,29);p.drawLine(8,29,15,23);}
    else if(name=="connections"){p.drawEllipse(QRectF(3,9,15,15));p.drawEllipse(QRectF(14,3,15,15));}
    else if(name=="settings"){p.drawEllipse(QRectF(7,7,18,18));p.drawEllipse(QRectF(13,13,6,6));for(int a=0;a<8;++a){p.save();p.translate(16,16);p.rotate(a*45);p.drawLine(0,10,0,14);p.restore();}}
    else if(name=="close"){p.setPen(QPen(QColor("#d92e40"),2,Qt::SolidLine,Qt::RoundCap));p.drawArc(QRectF(5,5,22,22),130*16,280*16);p.drawLine(16,2,16,15);}
    else{p.drawRoundedRect(QRectF(7,3,19,26),2,2);p.drawLine(11,12,22,12);p.drawLine(11,18,22,18);}
    return pixmap;
}
QPushButton* button(const QString& text,QWidget* parent=nullptr){auto* b=new QPushButton(text,parent);b->setCursor(Qt::PointingHandCursor);return b;}
QString cell(const QJsonObject& row,const QString& key){const auto v=row[key];return v.isString()?v.toString():v.isUndefined()?QString{}:QString::fromUtf8(QJsonDocument(QJsonArray{v}).toJson(QJsonDocument::Compact)).mid(1).chopped(1);}
void populate(QTableWidget* table,const QJsonArray& rows,const QStringList& fields){
    table->setRowCount(rows.size());
    for(int r=0;r<rows.size();++r)for(int c=0;c<fields.size();++c){
        auto* item=new QTableWidgetItem(cell(rows[r].toObject(),fields[c]));
        item->setData(Qt::UserRole,rows[r].toObject());table->setItem(r,c,item);
    }
}
}
MainView::MainView(QWidget* parent):QMainWindow(parent) {
    QFontDatabase::addApplicationFont("C:/Windows/Fonts/segoeui.ttf");
    QFontDatabase::addApplicationFont("C:/Windows/Fonts/seguisb.ttf");
    QFontDatabase::addApplicationFont("C:/Windows/Fonts/segoeuib.ttf");
    setFont(QFont("Segoe UI",10));
    setWindowTitle("Haslo");resize(1500,940);setMinimumSize(1080,720);
    auto* root=new QWidget;root->setObjectName("appRoot");setCentralWidget(root);auto* shell=new QHBoxLayout(root);shell->setContentsMargins(0,0,0,0);shell->setSpacing(0);
    auto* sidebar=new QFrame;sidebar->setObjectName("sidebar");sidebar->setFixedWidth(260);auto* nav=new QVBoxLayout(sidebar);nav->setContentsMargins(20,28,20,20);nav->setSpacing(7);
    auto* logo=new QLabel;logo->setPixmap(QPixmap(":/haslo/symbol.png").scaled(190,110,Qt::KeepAspectRatio,Qt::SmoothTransformation));logo->setAlignment(Qt::AlignCenter);logo->setObjectName("brandSymbol");nav->addWidget(logo);
    auto* brand=new QLabel("Haslo");brand->setObjectName("brand");nav->addWidget(brand);auto* tagline=new QLabel("TU ESPACIO INTELIGENTE");tagline->setObjectName("eyebrow");nav->addWidget(tagline);nav->addSpacing(24);
    const QStringList titles={"Inicio","Chats","Conexiones","Configuración","Apuntes"};
    auto* group=new QButtonGroup(this);group->setExclusive(true);
    const QStringList navIcons={"home","chat","connections","settings","notes"};
    for(int i=0;i<titles.size();++i){auto* b=button(titles[i]);b->setIcon(QIcon(lineIcon(navIcons[i])));b->setIconSize(QSize(23,23));b->setCheckable(true);b->setObjectName("nav");group->addButton(b,i);navigation.append(b);nav->addWidget(b);if(i==0)b->setChecked(true);connect(b,&QPushButton::clicked,this,[this,i]{showPage(i);emit intent("navigate",{{"index",i}});});}
    nav->addSpacing(26);auto* divider=new QFrame;divider->setObjectName("divider");divider->setFixedHeight(1);nav->addWidget(divider);nav->addSpacing(12);auto* heading=new QHBoxLayout;auto* projectHeading=new QLabel("PROYECTOS Y CHATS");projectHeading->setObjectName("eyebrow");heading->addWidget(projectHeading);auto* add=button("+");add->setObjectName("compact");add->setFixedSize(30,30);heading->addWidget(add);nav->addLayout(heading);
    auto* create=new QMenu(add);create->addAction("Nuevo proyecto",this,[this]{emit intent("project.create",{});});create->addAction("Nuevo chat libre",this,[this]{emit intent("chat.create",{});});add->setMenu(create);
    tree=new QTreeWidget;tree->setHeaderHidden(true);tree->setObjectName("projects");tree->setContextMenuPolicy(Qt::CustomContextMenu);nav->addWidget(tree,1);
    connect(tree,&QTreeWidget::itemClicked,this,[this](QTreeWidgetItem* item,int){if(item->data(0,Qt::UserRole+1)=="chat"){showPage(1);emit intent("chat.open",{{"id",item->data(0,Qt::UserRole).toString()}});}});
    connect(tree,&QTreeWidget::customContextMenuRequested,this,[this](QPoint point){
        auto* item=tree->itemAt(point);if(!item)return;const auto kind=item->data(0,Qt::UserRole+1).toString();const auto id=item->data(0,Qt::UserRole).toString();QMenu menu;
        if(kind!="chat")menu.addAction("Nuevo chat",this,[this,id]{emit intent("chat.create",{{"project_id",id}});});
        if(!id.isEmpty()){menu.addAction("Renombrar",this,[this,id,kind,item]{emit intent(kind+".rename",{{"id",id},{"title",item->text(0)}});});menu.addAction("Eliminar",this,[this,id,kind]{emit intent(kind+".delete",{{"id",id}});});}menu.exec(tree->viewport()->mapToGlobal(point));
    });
    auto* off=button("Apagar Haslo");off->setIcon(QIcon(lineIcon("close")));off->setIconSize(QSize(23,23));off->setObjectName("danger");nav->addWidget(off);connect(off,&QPushButton::clicked,this,[this]{emit intent("shutdown",{});});shell->addWidget(sidebar);
    auto* body=new QVBoxLayout;body->setContentsMargins(26,20,26,24);body->setSpacing(26);shell->addLayout(body,1);
    auto* topbar=new QFrame;topbar->setObjectName("topbar");topbar->setMinimumHeight(66);auto* bar=new QHBoxLayout(topbar);bar->setContentsMargins(22,10,14,10);status=new QLabel("<span style='color:#19ad66'>●</span>  Servicio local");bar->addWidget(status);bar->addStretch();auto* theme=button("◑");theme->setText("Tema");theme->setObjectName("compact");theme->setFixedSize(66,38);bar->addWidget(theme);connect(theme,&QPushButton::clicked,this,[this]{dark=!dark;applyTheme();emit intent("theme",{{"dark",dark}});});body->addWidget(topbar);
    pages=new QStackedWidget;body->addWidget(pages,1);
    
    auto* homeScroll=new QScrollArea;homeScroll->setWidgetResizable(true);homeScroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    overview=new QWidget;auto* home=new QVBoxLayout(overview);home->setContentsMargins(0,0,0,0);home->setSpacing(20);
    auto* welcome=new QLabel("Inicio");welcome->setObjectName("heading");home->addWidget(welcome);
    auto* hero=new QFrame;hero->setObjectName("homeHero");auto* heroBox=new QVBoxLayout(hero);heroBox->setContentsMargins(30,28,30,28);heroBox->setSpacing(12);
    auto* eyebrow=new QLabel("TU ESPACIO DE TRABAJO");eyebrow->setObjectName("eyebrow");heroBox->addWidget(eyebrow);
    auto* heroTitle=new QLabel("¿Qué hacemos hoy?");heroTitle->setObjectName("heading");heroBox->addWidget(heroTitle);
    auto* heroText=new QLabel("Conversa, organiza tus pendientes y trabaja con tu computadora desde un solo lugar.");heroText->setWordWrap(true);heroText->setObjectName("cardDescription");heroBox->addWidget(heroText);
    auto* shortcuts=new QHBoxLayout;shortcuts->setSpacing(12);
    for(const auto& entry:QList<QPair<QString,int>>{{"Ir a mis chats  →",1},{"Administrar conexiones",2}}){auto* b=button(entry.first);b->setObjectName(entry.second==1?"primary":"quiet");shortcuts->addWidget(b);connect(b,&QPushButton::clicked,this,[this,entry]{showPage(entry.second);emit intent("navigate",{{"index",entry.second}});});}
    shortcuts->addStretch();heroBox->addLayout(shortcuts);home->addWidget(hero);
    auto* workspaceActions=new QHBoxLayout;workspaceActions->setSpacing(12);
    for(const auto& action:QList<RowAction>{{"alerts.list","Recordatorios"},{"files.list","Archivos"},{"monitors","Monitores"}}){auto* b=button(action.label);b->setObjectName("quiet");workspaceActions->addWidget(b);connect(b,&QPushButton::clicked,this,[this,action]{emit intent(action.id,{});});}
    workspaceActions->addStretch();home->addLayout(workspaceActions);
    auto* metrics=new QHBoxLayout;metrics->setSpacing(16);
    for(const auto& entry:QList<QPair<QString,QString>>{{"CPU","homeCpu"},{"Memoria RAM","homeRam"},{"Tareas en ejecución","homeTasks"},{"Archivos generados","homeFiles"}}){auto* card=new QFrame;card->setObjectName("contextPanel");auto* l=new QVBoxLayout(card);l->setContentsMargins(22,20,22,20);auto* title=new QLabel(entry.first);title->setObjectName("muted");l->addWidget(title);auto* value=new QLabel("—");value->setObjectName(entry.second);value->setProperty("metric",true);l->addWidget(value);metrics->addWidget(card,1);}
    home->addLayout(metrics);
    auto* activityCard=new QFrame;activityCard->setObjectName("contextPanel");auto* activityBox=new QVBoxLayout(activityCard);activityBox->setContentsMargins(26,24,26,24);activityBox->setSpacing(16);
    auto* activityTitle=new QLabel("Actividad reciente");activityTitle->setObjectName("subheading");activityBox->addWidget(activityTitle);
    auto* activityList=new QWidget;activityList->setObjectName("homeActivity");auto* activityLayout=new QVBoxLayout(activityList);activityLayout->setContentsMargins(0,0,0,0);activityLayout->setSpacing(10);activityLayout->addWidget(new QLabel("Tus próximas acciones aparecerán aquí."));
    activityBox->addWidget(activityList);home->addWidget(activityCard);home->addStretch();homeScroll->setWidget(overview);pages->addWidget(homeScroll);

    auto* chat=new QWidget;auto* chatBox=new QVBoxLayout(chat);chatBox->setContentsMargins(0,0,0,0);chatBox->setSpacing(14);auto* chatHeader=new QHBoxLayout;chatTitle=new QLabel("Tu espacio de conversación");chatTitle->setObjectName("heading");chatHeader->addWidget(chatTitle,1);for(const auto& a:QList<RowAction>{{"chat.context","Contexto"},{"chat.import","Importar"},{"chat.summary","Resumir"}}){auto* b=button(a.label);b->setObjectName("quiet");chatHeader->addWidget(b);connect(b,&QPushButton::clicked,this,[this,a]{emit intent(a.id,{});});}chatBox->addLayout(chatHeader);
    transcript=new QScrollArea;transcript->setWidgetResizable(true);transcript->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);transcript->setObjectName("chatHistory");messagesCanvas=new QWidget;messagesCanvas->setObjectName("messagesCanvas");messagesLayout=new QVBoxLayout(messagesCanvas);messagesLayout->setContentsMargins(22,28,22,24);messagesLayout->setSpacing(18);chatEmpty=new QLabel("<div align='center'><h2>¿Qué hacemos hoy?</h2><p>Escribe una instrucción para empezar con Haslo.</p></div>");chatEmpty->setObjectName("emptyChat");chatEmpty->setAlignment(Qt::AlignCenter);messagesLayout->addWidget(chatEmpty,1);messagesLayout->addStretch();transcript->setWidget(messagesCanvas);chatBox->addWidget(transcript,1);
    auto* composer=new QFrame;composer->setObjectName("composer");auto* compose=new QHBoxLayout(composer);compose->setContentsMargins(14,12,12,12);compose->setSpacing(12);input=new QLineEdit;input->setObjectName("chatInput");input->setPlaceholderText("Escribe una instrucción para Haslo…");send=button("Enviar  →");send->setObjectName("primary");send->setMinimumWidth(100);compose->addWidget(input,1);compose->addWidget(send);chatBox->addWidget(composer);auto* chatNote=new QLabel("Cada conversación conserva su propio contexto.");chatNote->setObjectName("caption");chatNote->setAlignment(Qt::AlignCenter);chatBox->addWidget(chatNote);pages->addWidget(chat);
    auto submit=[this]{if(!input->text().trimmed().isEmpty())emit intent("chat.send",{{"text",input->text()}});};connect(send,&QPushButton::clicked,this,submit);connect(input,&QLineEdit::returnPressed,this,submit);
    connections=new QTabWidget;


    auto* mobile=new QWidget;auto* mobileBox=new QVBoxLayout(mobile);mobileBox->setContentsMargins(4,12,4,12);mobileBox->setSpacing(18);
    auto* mobileHeading=new QLabel("Tu PC, en tu bolsillo.");mobileHeading->setObjectName("heading");mobileBox->addWidget(mobileHeading);
    auto* mobileSubtitle=new QLabel("Vincula Haslo Android y continúa desde donde estés.");mobileSubtitle->setObjectName("muted");mobileBox->addWidget(mobileSubtitle);
    auto* pairing=new QFrame;pairing->setObjectName("homeHero");auto* pairBox=new QHBoxLayout(pairing);pairBox->setContentsMargins(28,26,28,26);pairBox->setSpacing(28);
    auto* info=new QVBoxLayout;info->setSpacing(14);auto* mode=new QLabel("CONEXIÓN MÓVIL · HTTPS");mode->setObjectName("eyebrow");info->addWidget(mode);
    auto* mobileState=new QLabel("Sin conexión");mobileState->setObjectName("mobileState");mobileState->setWordWrap(true);stateLabels["mobile"]=mobileState;info->addWidget(mobileState);
    mobilePairing=new QLabel("1   Inicia la conexión en esta PC.\n2   Abre Haslo Android y pulsa Escanear QR.\n3   Apunta a esta pantalla. Listo.");mobilePairing->setObjectName("mobilePairing");mobilePairing->setWordWrap(true);mobilePairing->setTextInteractionFlags(Qt::TextSelectableByMouse);info->addWidget(mobilePairing,1);
    auto* actions=new QHBoxLayout;actions->setSpacing(10);
    for(const auto& a:QList<RowAction>{{"mobile.start","Iniciar conexión"},{"mobile.pair","Renovar QR"},{"mobile.stop","Desconectar"}}){auto* b=button(a.label);b->setProperty("mobileAction",a.id);b->setObjectName(a.id=="mobile.start"?"primary":"quiet");actions->addWidget(b);connect(b,&QPushButton::clicked,this,[this,a]{emit intent(a.id,{});});}info->addLayout(actions);
    auto* footnote=new QLabel("Sin cuentas adicionales · Enlace temporal · Tu PC permanece encendida");footnote->setObjectName("caption");footnote->setWordWrap(true);info->addWidget(footnote);
    pairBox->addLayout(info,1);auto* qrCard=new QFrame;qrCard->setObjectName("qrCard");auto* qrBox=new QVBoxLayout(qrCard);qrBox->setContentsMargins(18,18,18,18);qrBox->setSpacing(10);
    mobileQr=new QLabel("Tu QR aparecerá aquí");mobileQr->setObjectName("mobileQr");mobileQr->setWordWrap(true);mobileQr->setAlignment(Qt::AlignCenter);mobileQr->setFixedSize(230,230);qrBox->addWidget(mobileQr);
    auto* qrCaption=new QLabel("Escanear desde Haslo Android");qrCaption->setObjectName("qrCaption");qrCaption->setAlignment(Qt::AlignCenter);qrBox->addWidget(qrCaption);pairBox->addWidget(qrCard,0,Qt::AlignVCenter);mobileBox->addWidget(pairing);
    auto* deviceHeader=new QHBoxLayout;auto* deviceTitle=new QLabel("Dispositivos vinculados");deviceTitle->setObjectName("subheading");deviceHeader->addWidget(deviceTitle,1);
    for(const auto& a:QList<RowAction>{{"mobile.refresh","Actualizar"},{"help.mobile","Ayuda"}}){auto* b=button(a.label);b->setObjectName("cardAction");deviceHeader->addWidget(b);connect(b,&QPushButton::clicked,this,[this,a]{emit intent(a.id,{});});}mobileBox->addLayout(deviceHeader);
    mobileDevices=new QTableWidget;mobileDevices->setColumnCount(3);mobileDevices->setHorizontalHeaderLabels({"Dispositivo","Última conexión","Acciones"});mobileDevices->horizontalHeader()->setSectionResizeMode(QHeaderView::Stretch);mobileDevices->verticalHeader()->hide();mobileDevices->verticalHeader()->setDefaultSectionSize(60);mobileDevices->setShowGrid(false);mobileDevices->setEditTriggers(QAbstractItemView::NoEditTriggers);mobileDevices->setSelectionBehavior(QAbstractItemView::SelectRows);mobileDevices->setMinimumHeight(170);mobileDevices->setMaximumHeight(250);mobileBox->addWidget(mobileDevices);
    auto* deviceHint=new QLabel("Revocar acceso elimina la credencial de ese teléfono. Desconectar cierra el enlace para todos.");deviceHint->setObjectName("caption");deviceHint->setWordWrap(true);mobileBox->addWidget(deviceHint);mobileBox->addStretch();
    mobileBox->setSizeConstraint(QLayout::SetMinimumSize);auto* mobileScroll=new QScrollArea;mobileScroll->setWidgetResizable(true);mobileScroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);mobileScroll->setWidget(mobile);connections->addTab(mobileScroll,"Haslo Móvil");
    connections->addTab(actionPanel("google","Autoriza Classroom, Drive y Calendar.",{{"google.upload","Cargar JSON OAuth"},{"google.connect","Autorizar"},{"google.disconnect","Desconectar"},{"google.delete","Eliminar"},{"google.profile","Perfil"},{"help.google","Ayuda"}}),"Google");
    connections->addTab(actionPanel("dutic","Sincroniza tu calendario privado iCal.",{{"dutic.configure","Configurar URL"},{"dutic.delete","Eliminar"},{"help.dutic","Ayuda"}}),"DUTIC");pages->addWidget(connections);

    settings=new QTabWidget;auto* keyPage=dataPage("Claves API",keys,{"Nombre","Proveedor","Clave","Estado","Modelos","Acciones"});keys->setObjectName("apiKeys");
    auto* keyBox=qobject_cast<QVBoxLayout*>(keyPage->layout());auto* toolsRow=new QHBoxLayout;
    auto* hint=new QLabel("Administra tus proveedores sin interrumpir tus conversaciones.");hint->setObjectName("muted");hint->setWordWrap(true);toolsRow->addWidget(hint,1);
    auto* addKey=button("+  Agregar clave");addKey->setObjectName("primary");toolsRow->addWidget(addKey);connect(addKey,&QPushButton::clicked,this,[this]{emit intent("keys.add",{});});keyBox->insertLayout(1,toolsRow);
    auto* safety=new QLabel("Las claves se muestran ocultas. Usa el menú de cada fila para comprobar, editar o copiar.");safety->setObjectName("caption");safety->setWordWrap(true);keyBox->addWidget(safety);settings->addTab(keyPage,"Claves API");
    settings->addTab(actionPanel("models","Preferencias y consumo real reportado.",{{"models.select","Seleccionar modelo"},{"models.usage","Ver consumo"},{"web.preferences","Generación web"},{"privacy","Privacidad"}}),"Modelos y preferencias");pages->addWidget(settings);
    auto* notebook=dataPage("Apuntes",notes,{"Título","Contenido","Fecha","Aviso"});
    notebook->setObjectName("notebookPage");
    notebook->setStyleSheet(R"(
        QWidget#notebookPage { background:#f6f8fc; border-radius:12px; }
        QWidget#notebookPage QWidget { color:#192943; }
        QCalendarWidget { background:#ffffff; border:1px solid #dce5f2; border-radius:10px; }
        QCalendarWidget QWidget#qt_calendar_navigationbar { background:#eaf1fb; }
        QCalendarWidget QToolButton { background:#eaf1fb; color:#184b9c; border:0; }
        QCalendarWidget QSpinBox, QCalendarWidget QMenu { background:#ffffff; color:#192943; }
        QCalendarWidget QAbstractItemView { background:#ffffff; alternate-background-color:#f0f5fb; color:#344968; }
        QCalendarWidget QTableView::item { background:#f0f5fb; color:#344968; }
        QTableWidget { background:#ffffff; alternate-background-color:#f7faff;
            border:1px solid #dce5f2; selection-background-color:#dce9ff; selection-color:#192943; }
        QTableWidget::item { border-bottom:1px solid #e3ebf6; }
        QHeaderView::section { background:#edf3fb; color:#344968; }
        QLineEdit { background:#ffffff; border:1px solid #dce5f2; }
        QPushButton { background:#ffffff; border:1px solid #d4dfef; color:#244d87; }
        QWidget#notebookPage QPushButton#notebookNew { background:#175bc1; color:#ffffff; font-weight:600; }
        QPushButton:hover { border-color:#6b98d8; }
        QPushButton:disabled { color:#657690; background:#edf1f7; }
        QLabel#notebookDay { background:#ffffff; padding:14px; border:1px solid #dce5f2; border-radius:10px; }
    )");
    auto* notebookLayout=qobject_cast<QVBoxLayout*>(notebook->layout());
    auto* noteActions=new QHBoxLayout;
    noteCalendar=new NotebookCalendar;
    noteCalendar->setLocale(QLocale(QLocale::Spanish,QLocale::Peru));
    noteCalendar->setFirstDayOfWeek(Qt::Monday);
    noteCalendar->setVerticalHeaderFormat(QCalendarWidget::NoVerticalHeader);
    noteCalendar->setMinimumHeight(280);
    auto* calendarRow=new QHBoxLayout;
    calendarRow->addWidget(noteCalendar,3);
    notebookLayout->insertLayout(1,calendarRow);
    auto* legend=new QLabel("Verde: apuntes del día  ·  Naranja: avisos y entregas del día");
    notebookLayout->insertWidget(2,legend);
    notebookTasks=new QLabel;
    notebookTasks->setObjectName("notebookDay");
    notebookTasks->setTextFormat(Qt::PlainText);
    notebookTasks->setWordWrap(true);
    notebookTasks->setAlignment(Qt::AlignTop|Qt::AlignLeft);
    auto* dueScroll=new QScrollArea;
    dueScroll->setWidgetResizable(true);
    dueScroll->setFrameShape(QFrame::NoFrame);
    dueScroll->setMinimumWidth(220);
    dueScroll->setWidget(notebookTasks);
    calendarRow->addWidget(dueScroll,2);
    connect(noteCalendar,&QCalendarWidget::selectionChanged,this,&MainView::renderNotebookDay);
    connect(noteCalendar,&QCalendarWidget::currentPageChanged,this,[this](int year,int month){
        const auto selected=noteCalendar->selectedDate();
        if(selected.year()!=year||selected.month()!=month)noteCalendar->setSelectedDate(QDate(year,month,1));
    });
    for(const auto& action:QList<RowAction>{{"notes.add","Nuevo apunte"},{"notes.view","Ver"},{"notes.edit","Editar"},{"notes.delete","Eliminar"}}){
        auto* control=button(action.label);
        if(action.id=="notes.add")control->setObjectName("notebookNew");
        else{
            control->setEnabled(false);
            connect(notes,&QTableWidget::itemSelectionChanged,this,[this,control]{
                control->setEnabled(!notes->selectedItems().isEmpty());
            });
        }
        noteActions->addWidget(control);
        connect(control,&QPushButton::clicked,this,[this,action]{
            if(action.id=="notes.add"){emit intent(action.id,{});return;}
            if(auto* first=notes->item(notes->currentRow(),0)){
                const auto note=first->data(Qt::UserRole).toJsonObject();
                if(action.id=="notes.view"){
                    auto* dialog=new QDialog(this);
                    dialog->setAttribute(Qt::WA_DeleteOnClose);
                    dialog->setWindowTitle(note["title"].toString());
                    dialog->resize(650,460);
                    dialog->setStyleSheet("QDialog,QPlainTextEdit{background:#ffffff;color:#192943;} QPushButton{background:#edf3fb;color:#184b9c;}");
                    auto* layout=new QVBoxLayout(dialog);
                    auto* reading=new QPlainTextEdit(note["body"].toString(),dialog);
                    reading->setReadOnly(true);
                    layout->addWidget(reading);
                    auto* close=button("Cerrar",dialog);
                    connect(close,&QPushButton::clicked,dialog,&QDialog::accept);
                    layout->addWidget(close,0,Qt::AlignRight);
                    dialog->open();
                }
                else emit intent(action.id,note);
            }
        });
    }
    noteActions->addStretch();
    notebookLayout->insertLayout(3,noteActions);
    connect(notes,&QTableWidget::cellDoubleClicked,this,[this](int row,int){
        if(auto* first=notes->item(row,0))emit intent("notes.edit",first->data(Qt::UserRole).toJsonObject());
    });
    pages->addWidget(notebook);
    renderNotebookDay();
    alerts=nullptr;files=nullptr;activity=nullptr;
    setWindowIcon(QIcon(":/haslo/icon.ico"));applyTheme();showPage(0);
}
QWidget* MainView::actionPanel(const QString& id,const QString& description,const QList<RowAction>& actions){
    auto* w=new QWidget;auto* l=new QVBoxLayout(w);l->setContentsMargins(4,16,4,8);l->setSpacing(20);
    auto* card=new QFrame;card->setObjectName("contextPanel");auto* cardBox=new QVBoxLayout(card);cardBox->setContentsMargins(28,28,28,28);cardBox->setSpacing(20);cardBox->setSizeConstraint(QLayout::SetMinimumSize);card->setSizePolicy(QSizePolicy::Preferred,QSizePolicy::Minimum);
    auto* header=new QHBoxLayout;auto* icon=new QLabel;icon->setPixmap(lineIcon(id=="google"?"calendar":id=="dutic"?"classroom":"connections"));icon->setAlignment(Qt::AlignCenter);icon->setObjectName("titleIcon");icon->setFixedSize(58,58);header->addWidget(icon);auto* title=new QLabel(description);title->setObjectName("subheading");title->setWordWrap(true);header->addWidget(title,1);cardBox->addLayout(header);
    auto* state=new QLabel(id=="models"?"Elige cómo trabaja Haslo, consulta el consumo registrado y administra tus preferencias de privacidad.":"Consultando el estado de la conexión…");state->setObjectName("connectionDetail");state->setWordWrap(true);stateLabels[id]=state;cardBox->addWidget(state);
    auto* grid=new QGridLayout;grid->setSpacing(12);int i=0;for(const auto& a:actions){auto* b=button(a.label);b->setObjectName(i==0?"primary":a.id.contains("delete")||a.id.contains("disconnect")?"danger":"quiet");grid->addWidget(b,i/3,i%3);++i;connect(b,&QPushButton::clicked,this,[this,a]{emit intent(a.id,{});});}cardBox->addLayout(grid);l->addWidget(card);l->addStretch();return w;
}
QWidget* MainView::dataPage(const QString& title,QTableWidget*& table,const QStringList& headers){
    auto* page=new QWidget;auto* box=new QVBoxLayout(page);auto* label=new QLabel(title);label->setObjectName("heading");box->addWidget(label);auto* search=new QLineEdit;search->setPlaceholderText("Buscar…");box->addWidget(search);table=new QTableWidget;table->setColumnCount(headers.size());table->setHorizontalHeaderLabels(headers);table->horizontalHeader()->setSectionResizeMode(QHeaderView::Stretch);table->setSelectionBehavior(QAbstractItemView::SelectRows);table->setSelectionMode(QAbstractItemView::SingleSelection);table->setEditTriggers(QAbstractItemView::NoEditTriggers);table->verticalHeader()->hide();table->verticalHeader()->setDefaultSectionSize(66);table->horizontalHeader()->setMinimumHeight(48);table->setShowGrid(false);table->setAlternatingRowColors(true);table->setWordWrap(false);table->setTextElideMode(Qt::ElideRight);box->setSpacing(16);box->setContentsMargins(4,16,4,8);search->setPlaceholderText("Buscar en la tabla…");box->addWidget(table,1);connect(search,&QLineEdit::textChanged,table,[table](const QString& text){for(int r=0;r<table->rowCount();++r){bool match=false;for(int c=0;c<table->columnCount();++c)if(table->item(r,c)&&table->item(r,c)->text().contains(text,Qt::CaseInsensitive))match=true;table->setRowHidden(r,!match);}});return page;
}
void MainView::setCatalog(const QJsonObject& catalog,const QString& selected){
    QSet<QString> collapsed;for(int i=0;i<tree->topLevelItemCount();++i)if(!tree->topLevelItem(i)->isExpanded())collapsed.insert(tree->topLevelItem(i)->data(0,Qt::UserRole).toString());
    tree->clear();auto projects=catalog["projects"].toArray();projects.append(QJsonObject{{"id",""},{"title","Chats libres"}});
    for(const auto& p:projects){auto project=p.toObject();auto* group=new QTreeWidgetItem(tree,{project["title"].toString()});group->setData(0,Qt::UserRole,project["id"].toString());group->setData(0,Qt::UserRole+1,"project");group->setExpanded(!collapsed.contains(project["id"].toString()));
        for(const auto& c:catalog["chats"].toArray()){const auto chat=c.toObject();if(chat["project_id"].toString()!=project["id"].toString())continue;auto* item=new QTreeWidgetItem(group,{chat["title"].toString()});item->setData(0,Qt::UserRole,chat["id"]);item->setData(0,Qt::UserRole+1,"chat");if(chat["id"].toString()==selected)tree->setCurrentItem(item);}}
}
void MainView::showChat(const QJsonObject& chat){
    chatTitle->setText(chat["title"].toString());bubbles.clear();
    while(messagesLayout->count()){auto* item=messagesLayout->takeAt(0);if(item->widget()&&item->widget()!=chatEmpty)item->widget()->deleteLater();delete item;}
    chatEmpty->hide();messagesLayout->addWidget(chatEmpty);messagesLayout->addStretch();
    for(const auto& v:chat["messages"].toArray()){auto m=v.toObject();appendMessage(m["role"].toString(),m["content"].toString());const auto meta=QJsonDocument::fromJson(m["meta"].toString().toUtf8()).object();showAttachments(meta);if(meta["duration_ms"].toInt()>0)setLastResponseTime(meta["duration_ms"].toInt());}
    chatEmpty->setVisible(chat["messages"].toArray().isEmpty());showPage(1);layoutBubbles();
}
void MainView::appendMessage(const QString& role,const QString& text){
    chatEmpty->hide();const bool user=role=="user";
    auto* bubble=new QFrame;bubble->setObjectName(user?"userBubble":"assistantBubble");
    if(user)bubble->setProperty("preferredWidth",qMax(180,QFontMetrics(QFont("Segoe UI",11)).horizontalAdvance(text.section('\n',0,0))+48));
    auto* box=new QVBoxLayout(bubble);box->setContentsMargins(20,16,20,18);box->setSpacing(8);
    auto* author=new QLabel(user?"TÚ":"HASLO");author->setObjectName("messageAuthor");box->addWidget(author);
    haslo::addChatContent(box,text,this,[this](QString url){emit intent("open.link",{{"url",url}});});
    messagesLayout->insertWidget(messagesLayout->count()-1,bubble,0,user?Qt::AlignRight:Qt::AlignLeft);bubbles.append(bubble);layoutBubbles();
    QTimer::singleShot(0,this,[this]{transcript->verticalScrollBar()->setValue(transcript->verticalScrollBar()->maximum());});
}
void MainView::setLastResponseTime(int milliseconds){
    if(bubbles.isEmpty()||milliseconds<=0)return;auto* label=new QLabel(milliseconds<1000?QString::number(milliseconds)+" ms":QString::number(milliseconds/1000.0,'f',1)+" s");label->setObjectName("caption");qobject_cast<QVBoxLayout*>(bubbles.last()->layout())->addWidget(label);
}
void MainView::layoutBubbles(){
    const int available=qMax(300,transcript->viewport()->width()-48);
    for(auto* bubble:bubbles){int width=qMin(820,int(available*0.87));if(bubble->property("preferredWidth").isValid())width=qMin(width,bubble->property("preferredWidth").toInt());bubble->setFixedWidth(width);}
}
void MainView::resizeEvent(QResizeEvent* event){QMainWindow::resizeEvent(event);if(transcript)layoutBubbles();}
void MainView::showPage(int index){pages->setCurrentIndex(index);if(index>=0&&index<navigation.size())navigation[index]->setChecked(true);}
void MainView::closeEvent(QCloseEvent* event){
    if(allowClose){event->accept();return;}
    event->ignore();
    emit intent("shutdown",{});
}
void MainView::finishShutdown(){
    allowClose=true;
    close();
    QApplication::quit();
}
void MainView::setSending(bool busy){send->setEnabled(!busy);send->setText(busy?"Trabajando…":"Enviar");input->setEnabled(!busy);}
void MainView::setInput(const QString& text){input->setText(text);input->setFocus();showPage(1);}
void MainView::setDark(bool value){dark=value;applyTheme();}
void MainView::setChatBusy(bool value){setSending(value);}
void MainView::setStatus(const QJsonObject& data){
    const auto t=data["telemetry"].toObject();status->setText(QString("●  Servicio activo     |     CPU %1%     |     RAM %2%").arg(t["cpu_percent"].toDouble()).arg(t["ram_percent"].toDouble()));

    const auto metric=[this](const char* name,const QString& value){if(auto* label=overview->findChild<QLabel*>(name))label->setText(value);};
    metric("homeCpu",t.contains("cpu_percent")?QString::number(t["cpu_percent"].toDouble(),'f',1)+"%":"—");
    metric("homeRam",t.contains("ram_percent")?QString::number(t["ram_percent"].toDouble(),'f',1)+"%":"—");
    metric("homeTasks",QString::number(data["workers"].toObject()["active_count"].toInt()));
    metric("homeFiles",QString::number(data["generated_projects"].toArray().size()));
    auto* list=overview->findChild<QWidget*>("homeActivity");auto* layout=qobject_cast<QVBoxLayout*>(list->layout());
    while(auto* item=layout->takeAt(0)){delete item->widget();delete item;}
    const auto events=data["activity"].toArray();
    if(events.isEmpty()){auto* empty=new QLabel("Todo listo para empezar. Abre un chat o revisa tus conexiones.");empty->setObjectName("muted");empty->setWordWrap(true);layout->addWidget(empty);}
    for(int i=0;i<qMin(5,events.size());++i){const auto event=events[i].toObject();auto* row=new QFrame;row->setObjectName("connectionRow");auto* l=new QVBoxLayout(row);l->setContentsMargins(16,12,16,12);auto* title=new QLabel(event["title"].toString());title->setTextFormat(Qt::PlainText);title->setWordWrap(true);title->setObjectName("rowTitle");l->addWidget(title);auto* detail=new QLabel(event["detail"].toString().left(220));detail->setTextFormat(Qt::PlainText);detail->setWordWrap(true);detail->setObjectName("caption");l->addWidget(detail);layout->addWidget(row);}
    if(files)populate(files,data["generated_projects"].toArray(),{"name","format","path"});
}
void MainView::setConnection(const QString& id,const QString& text){
    if(stateLabels.contains(id))stateLabels[id]->setText(text);
}

void MainView::setMobileState(const QJsonObject& state){
    const auto status=state["status"].toString();setConnection("mobile",status=="connected"?QString("●  Conexión activa"):status=="starting"?QString("●  Creando enlace seguro…"):status=="error"?state["detail"].toString():QString("○  Sin conexión"));
    for(auto* b:findChildren<QPushButton*>()){const auto action=b->property("mobileAction").toString();if(action=="mobile.start"){b->setEnabled(status!="connected"&&status!="starting");b->setText(status=="connected"?"Conexión activa":status=="starting"?"Conectando…":"Iniciar conexión");}else if(action=="mobile.pair")b->setEnabled(status=="connected");else if(action=="mobile.stop")b->setEnabled(status=="connected"||status=="starting");}
    if(status!="connected"){mobileQr->clear();mobileQr->setText(status=="starting"?"Creando enlace seguro…":"Tu QR aparecerá aquí");mobilePairing->setText("Escanea el QR desde Haslo Android. El teléfono debe tener acceso a Internet.");}
}
void MainView::setMobilePairing(const QJsonObject& data){const auto code=data["pair_code"].toString();mobileQr->setProperty("pairCode",code);QTimer::singleShot(300000,this,[this,code]{if(mobileQr->property("pairCode").toString()==code){mobileQr->clear();mobileQr->setText("QR vencido. Pulsa Renovar QR.");mobilePairing->setText("El código venció. Genera otro QR para vincular tu teléfono.");}});mobilePairing->setText("Escanea desde Haslo Android → Conexión\n\n"+data["suggested_urls"].toArray().first().toString()+"\n\nCódigo: "+data["pair_code"].toString()+"\n\nVálido durante 5 minutos y para un solo teléfono.\nUsa Renovar QR para vincular otro dispositivo.");}
void MainView::setMobileQr(QByteArray bytes){QPixmap image;if(image.loadFromData(bytes)){mobileQr->setText("");mobileQr->setPixmap(image.scaled(230,230,Qt::KeepAspectRatio,Qt::SmoothTransformation));}}
void MainView::setMobileDevices(const QJsonArray& rows){
    populate(mobileDevices,rows,{"name","last_seen",""});
    if(rows.isEmpty()){mobileDevices->setRowCount(1);auto* empty=new QTableWidgetItem("Aún no hay teléfonos vinculados. Escanea el QR para empezar.");empty->setFlags(Qt::ItemIsEnabled);mobileDevices->setItem(0,0,empty);mobileDevices->setSpan(0,0,1,3);return;}
    mobileDevices->clearSpans();
    for(int r=0;r<rows.size();++r){const auto row=rows[r].toObject();auto* revoke=button("Revocar acceso");revoke->setObjectName("cardAction");mobileDevices->setCellWidget(r,2,revoke);connect(revoke,&QPushButton::clicked,this,[this,row]{emit intent("mobile.revoke",row);});}
}
void MainView::showImage(QByteArray bytes){QPixmap image;if(!image.loadFromData(bytes)){showError("No se pudo mostrar la captura.");return;}auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Captura del monitor");auto* l=new QVBoxLayout(d);auto* label=new QLabel;label->setPixmap(image.scaled(1000,650,Qt::KeepAspectRatio,Qt::SmoothTransformation));l->addWidget(label);d->open();}
void MainView::saveFile(const QString& name,std::function<void(QString)> selected){const auto path=QFileDialog::getSaveFileName(this,"Guardar archivo",name);if(!path.isEmpty())selected(path);}

void MainView::setKeys(const QJsonArray& rows){
    QJsonArray display;
    for(const auto& v:rows){auto row=v.toObject();row["provider"]=row["provider"].toString()=="glm"?"GLM · Z.ai":"Google Gemini";row["masked"]="••••  "+row["suffix"].toString();row["model_count"]=row["models"].isArray()?row["models"].toArray().size():row["models"].toInt();display.append(row);}
    populate(keys,display,{"label","provider","masked","status","model_count",""});
    const QHash<QString,QString> labels={{"working","Funciona"},{"limited","Con límite"},{"error","Revisar"},{"offline","Sin conexión"},{"untested","Sin comprobar"}};
    for(int r=0;r<rows.size();++r){
        const auto original=rows[r].toObject();for(int c=0;c<keys->columnCount();++c)keys->item(r,c)->setData(Qt::UserRole,original);
        auto* item=keys->item(r,0);auto font=item->font();font.setBold(true);item->setFont(font);keys->item(r,4)->setTextAlignment(Qt::AlignCenter);
        keys->item(r,3)->setText("");
        auto* holder=new QWidget;auto* l=new QHBoxLayout(holder);l->setContentsMargins(8,0,8,0);auto* badge=new QLabel(labels.value(original["status"].toString(),"Sin comprobar"));badge->setObjectName("keyBadge");badge->setProperty("state",original["status"].toString());badge->setToolTip(original["message"].toString());l->addWidget(badge,0,Qt::AlignVCenter);l->addStretch();keys->setCellWidget(r,3,holder);
        auto* actions=new QWidget;auto* actionsBox=new QHBoxLayout(actions);actionsBox->setContentsMargins(6,6,6,6);auto* test=button("Comprobar");test->setObjectName("cardAction");actionsBox->addWidget(test);connect(test,&QPushButton::clicked,this,[this,original]{emit intent("keys.test",original);});auto* more=button("···");more->setObjectName("compact");more->setToolTip("Más acciones");auto* menu=new QMenu(more);
        for(const auto& action:QList<RowAction>{{"keys.edit","Editar"},{"keys.reveal","Mostrar clave"},{"keys.copy","Copiar clave"},{"keys.delete","Eliminar"}}){auto* option=menu->addAction(action.label);connect(option,&QAction::triggered,this,[this,original,action]{emit intent(action.id,original);});}
        more->setMenu(menu);actionsBox->addWidget(more);keys->setCellWidget(r,5,actions);
    }
    keys->horizontalHeader()->setDefaultAlignment(Qt::AlignLeft|Qt::AlignVCenter);
    keys->horizontalHeader()->setSectionResizeMode(0,QHeaderView::Stretch);
    for(int c=1;c<6;++c)keys->horizontalHeader()->setSectionResizeMode(c,QHeaderView::Fixed);
    keys->setColumnWidth(1,145);keys->setColumnWidth(2,115);keys->setColumnWidth(3,155);keys->setColumnWidth(4,80);keys->setColumnWidth(5,180);
}

void MainView::showUsage(const QJsonObject& data){QString text;haslo::TokenUsage total;for(auto it=data.begin();it!=data.end();++it){const auto row=it.value().toObject();haslo::TokenUsage usage{static_cast<qint64>(row["tokens"].toDouble()),0};total=total+usage;text+=it.key()+": "+describe(usage)+" · "+QString::number(row["requests"].toInt())+" consultas\n";}text+="\nTotal reportado: "+describe(total);showInformation("Consumo de modelos",text);}
void MainView::setNotes(const QJsonArray& rows){
    notebookRows=rows;
    static_cast<NotebookCalendar*>(noteCalendar)->setCounts(notebookRows,academicRows);
    renderNotebookDay();
}

void MainView::setNotebookTasks(const QJsonArray& rows){
    academicRows=rows;
    static_cast<NotebookCalendar*>(noteCalendar)->setCounts(notebookRows,academicRows);
    renderNotebookDay();
}

void MainView::renderNotebookDay(){
    const auto day=noteCalendar->selectedDate();
    QJsonArray rows;
    QStringList pending;
    for(const auto& value:notebookRows){
        const auto note=value.toObject();
        if(entryDate(note,"date")==day)rows.append(note);
        if(entryDate(note,"reminder")==day)pending.append(note["title"].toString());
    }
    for(const auto& value:academicRows){
        const auto task=value.toObject();
        if(entryDate(task,"due")==day)pending.append(task["title"].toString()+" · "+task["course"].toString());
    }
    notebookTasks->setText(noteCalendar->locale().toString(day,QLocale::LongFormat)+
        (pending.isEmpty()?"\nSin pendientes para este día.":"\nPendientes · "+pending.join("\n")));
    populate(notes,rows,{"title","body","date","reminder"});
    for(int index=0;index<rows.size();++index){
        const auto note=rows[index].toObject();
        const auto renderDate=[&note](const char* field){
            const auto ms=note[field].toVariant().toLongLong();
            return ms>0?QDateTime::fromMSecsSinceEpoch(ms).toString("dd/MM/yyyy HH:mm"):QString();
        };
        notes->item(index,2)->setText(renderDate("date"));
        const auto reminder=renderDate("reminder");
        notes->item(index,3)->setText(reminder.isEmpty()?"Sin aviso":
            reminder+(note["sound"].toBool()?" · Con sonido":""));
    }
}
void MainView::setAlerts(const QJsonArray& rows,bool routineEnabled){
    if(alertsDialog)alertsDialog->close();
    auto* d=new QDialog(this);alertsDialog=d;d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Automatizaciones");d->resize(880,540);auto* l=new QVBoxLayout(d);
    auto* routineBar=new QHBoxLayout;routineBar->setSpacing(10);
    auto* runPilot=button("Ejecutar piloto académico");runPilot->setObjectName("primary");routineBar->addWidget(runPilot);
    connect(runPilot,&QPushButton::clicked,this,[this]{emit intent("routines.run",{});});
    auto* toggleAuto=button(routineEnabled?"Revisión automática: Activada":"Revisión automática: Pausada");toggleAuto->setObjectName("quiet");routineBar->addWidget(toggleAuto);
    connect(toggleAuto,&QPushButton::clicked,this,[this,routineEnabled]{emit intent("routines.toggle",{{"enabled",!routineEnabled}});});
    auto* openWs=button("Abrir espacio de trabajo");openWs->setObjectName("quiet");openWs->setEnabled(false);routineBar->addWidget(openWs);
    auto* viewPlan=button("Ver plan");viewPlan->setObjectName("quiet");viewPlan->setEnabled(false);routineBar->addWidget(viewPlan);
    routineBar->addStretch();l->addLayout(routineBar);
    QTableWidget* table=nullptr;l->addWidget(dataPage("Vigilantes y recordatorios",table,{"Tipo","Detalle","Estado"}));populate(table,rows,{"condition_type","detail","status"});
    const QHash<QString,QString> states={{"active","Activo"},{"cancelled","Cancelado"},
        {"triggered","Activado"},{"failed","Falló"},{"read","Leído"},{"unread","Sin leer"}};
    for(int row=0;row<table->rowCount();++row){
        auto* type=table->item(row,0);
        type->setText(alertTypeLabel(type->text()));
        auto* state=table->item(row,2);
        state->setText(states.value(state->text(),state->text()));
    }
    auto selectedTaskId=[table]()->int{
        if(!table||table->currentRow()<0)return 0;
        const auto row=table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject();
        return row["metadata"].toObject()["task_id"].toInt();
    };
    connect(table,&QTableWidget::currentCellChanged,this,[openWs,viewPlan,selectedTaskId](int,int,int,int){const bool hasTask=selectedTaskId()>0;openWs->setEnabled(hasTask);viewPlan->setEnabled(hasTask);});
    connect(openWs,&QPushButton::clicked,this,[this,selectedTaskId]{const int tid=selectedTaskId();if(tid>0)emit intent("routines.prepare",{{"task_id",tid}});});
    connect(viewPlan,&QPushButton::clicked,this,[this,selectedTaskId]{const int tid=selectedTaskId();if(tid>0)emit intent("routines.plan",{{"task_id",tid}});});
    auto* add=button("Crear automatización");l->addWidget(add);connect(add,&QPushButton::clicked,this,[this]{emit intent("alerts.add",{});});auto* remove=button("Cancelar seleccionada");l->addWidget(remove);connect(remove,&QPushButton::clicked,this,[this,table]{if(table->currentRow()>=0)emit intent("alerts.delete",table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject());});d->open();
}
void MainView::showTaskPlan(const QJsonObject& data){
    auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Plan de acción");d->resize(780,600);
    auto* l=new QVBoxLayout(d);l->setSpacing(12);
    auto* header=new QLabel(data["title"].toString("Plan de acción"));header->setObjectName("subheading");header->setWordWrap(true);l->addWidget(header);
    const QString metaText=data["course"].toString()+"  ·  Entrega: "+data["due_at"].toString("Sin fecha");
    auto* meta=new QLabel(metaText);meta->setObjectName("muted");meta->setWordWrap(true);l->addWidget(meta);
    const auto files=data["files"].toArray();
    if(!files.isEmpty()){
        QStringList names;for(const auto& f:files)names<<QFileInfo(f.toString()).fileName();
        auto* filesLabel=new QLabel("Archivos: "+names.join(", "));filesLabel->setObjectName("caption");filesLabel->setWordWrap(true);l->addWidget(filesLabel);
    }
    auto* viewer=new QTextBrowser;viewer->setReadOnly(true);viewer->setOpenExternalLinks(true);
    viewer->setMarkdown(data["plan_markdown"].toString());l->addWidget(viewer,1);
    auto* actions=new QHBoxLayout;actions->addStretch();
    const int taskId=data["task_id"].toInt();
    if(taskId>0){
        auto* openFolder=button("Abrir carpeta");openFolder->setObjectName("primary");actions->addWidget(openFolder);
        connect(openFolder,&QPushButton::clicked,this,[this,taskId]{emit intent("routines.prepare",{{"task_id",taskId}});});
    }
    auto* closeBtn=button("Cerrar");closeBtn->setObjectName("quiet");actions->addWidget(closeBtn);
    connect(closeBtn,&QPushButton::clicked,d,&QDialog::accept);
    l->addLayout(actions);d->open();
}
void MainView::setFiles(const QJsonArray& rows){
    auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Archivos generados");d->resize(900,550);auto* l=new QVBoxLayout(d);QTableWidget* table=nullptr;l->addWidget(dataPage("Tus archivos",table,{"Nombre","Formato","Carpeta"}));populate(table,rows,{"name","ext","folder"});auto* open=button("Descargar archivo");l->addWidget(open);connect(open,&QPushButton::clicked,this,[this,table]{if(table->currentRow()>=0)emit intent("files.open",table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject());});d->open();
}
void MainView::addAttachment(const QString& path,const QString& label,bool image){
    if(bubbles.isEmpty())return;
    auto* button=new QPushButton(label);button->setObjectName("attachment");button->setIcon(QIcon(lineIcon("materials")));button->setCursor(Qt::PointingHandCursor);
    qobject_cast<QVBoxLayout*>(bubbles.last()->layout())->addWidget(button);
    connect(button,&QPushButton::clicked,this,[this,path,image]{
        if(image)emit intent("chat.image",{{"path",path}});
        else emit intent("open.link",{{"url",QUrl::fromLocalFile(path).toString()}});
    });
}
void MainView::showAttachments(const QJsonObject& response){
    for(const auto& image:response["images"].toArray())addAttachment(image.toString(),"Ver captura adjunta",true);
    for(const auto& file:response["files"].toArray())addAttachment(file.toString(),QFileInfo(file.toString()).fileName());
}
void MainView::showInformation(const QString& title,const QString& message){auto* d=new QMessageBox(QMessageBox::Information,title,message,QMessageBox::Ok,this);d->setAttribute(Qt::WA_DeleteOnClose);d->open();}
void MainView::showError(const QString& message){showInformation("No se pudo completar",message);}
void MainView::editForm(const QString& title,const QList<FieldSpec>& fields,std::function<void(QJsonObject)> accepted,
                        const QString& alternateAction){
    auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle(title);d->setMinimumWidth(500);auto* layout=new QFormLayout(d);QHash<QString,QWidget*> inputs;
    if(title=="Editar apunte"){
        d->setMinimumWidth(620);
        d->setStyleSheet("QDialog{background:#f6f8fc;} QWidget{color:#192943;} QLineEdit,QPlainTextEdit,QComboBox,QComboBox QAbstractItemView{background:#ffffff;color:#192943;border:1px solid #dce5f2;} QPushButton{background:#edf3fb;color:#184b9c;}");
    }
    for(const auto& field:fields){QWidget* w=nullptr;if(!field.choices.isEmpty()){auto* combo=new QComboBox;for(const auto& choice:field.choices)combo->addItem(field.key=="condition_type"?alertTypeLabel(choice):choice,choice);const int index=combo->findData(field.value);if(index>=0)combo->setCurrentIndex(index);w=combo;}else if(field.multiline){auto* text=new QPlainTextEdit(field.value);w=text;}else{auto* text=new QLineEdit(field.value);if(field.secret)text->setEchoMode(QLineEdit::Password);w=text;}inputs[field.key]=w;layout->addRow(field.label,w);}
    auto* buttons=new QDialogButtonBox(QDialogButtonBox::Save|QDialogButtonBox::Cancel);
    buttons->button(QDialogButtonBox::Save)->setText("Guardar");
    buttons->button(QDialogButtonBox::Cancel)->setText("Cancelar");
    layout->addRow(buttons);
    connect(buttons,&QDialogButtonBox::rejected,d,&QDialog::reject);
    const auto submit=[d,inputs,accepted](const QString& action){
        QJsonObject result;
        for(auto it=inputs.begin();it!=inputs.end();++it){
            if(auto* w=qobject_cast<QLineEdit*>(it.value()))result[it.key()]=w->text();
            else if(auto* w=qobject_cast<QPlainTextEdit*>(it.value()))result[it.key()]=w->toPlainText();
            else if(auto* w=qobject_cast<QComboBox*>(it.value()))result[it.key()]=w->currentData().toString();
        }
        if(!action.isEmpty())result["action"]=action;
        try{accepted(result);d->accept();}
        catch(const std::exception& error){QMessageBox::warning(d,"Revisa los datos",error.what());}
    };
    connect(buttons,&QDialogButtonBox::accepted,d,[submit]{submit({});});
    if(!alternateAction.isEmpty()){
        auto* improve=buttons->addButton(alternateAction,QDialogButtonBox::ActionRole);
        improve->setStyleSheet("background:#175bc1;color:white;font-weight:600;");
        connect(improve,&QPushButton::clicked,d,[submit,alternateAction]{submit(alternateAction);});
    }
    d->open();
}
void MainView::chooseFile(std::function<void(QString)> selected,const QString& filter){const auto file=QFileDialog::getOpenFileName(this,"Selecciona un archivo",{},filter);if(!file.isEmpty())selected(file);}
void MainView::confirm(const QString& title,const QString& message,std::function<void()> accepted){auto* d=new QMessageBox(QMessageBox::Question,title,message,QMessageBox::Yes|QMessageBox::Cancel,this);d->button(QMessageBox::Yes)->setText(title=="Cerrar y apagar Haslo"?"Cerrar y apagar":"Confirmar");d->button(QMessageBox::Cancel)->setText("Cancelar");d->setDefaultButton(QMessageBox::Cancel);d->setAttribute(Qt::WA_DeleteOnClose);connect(d,&QMessageBox::finished,this,[accepted](int result){if(result==QMessageBox::Yes)accepted();});d->open();}
void MainView::applyTheme(){
    const QString bg=dark?"#101726":"#f7f9fd",fg=dark?"#e8eefb":"#111e39",panel=dark?"#1a2538":"#ffffff",border=dark?"#2d3c54":"#dfe6f2",muted=dark?"#a2b1cb":"#697991",soft=dark?"#263a59":"#edf3ff",blue=dark?"#6ca7ff":"#0865ed";
    setStyleSheet(QString(R"QSS(
        QWidget { color:%2; background:transparent; font-family:'Segoe UI'; font-size:14px; }
        QMainWindow, QWidget#appRoot { background:%1; }
        QFrame#sidebar { background:%3; border-right:1px solid %4; }
        QLabel#brand { font-size:34px; font-weight:700; letter-spacing:-1px; padding-left:12px; }
        QLabel#brandSymbol { background:#ffffff; border-radius:16px; padding:8px; }
        QLabel#eyebrow { color:%5; font-size:10px; font-weight:600; letter-spacing:1px; padding:4px 0; }
        QLabel#heading { font-size:29px; font-weight:700; letter-spacing:-0.6px; }
        QLabel#subheading { font-size:19px; font-weight:700; }
        QLabel#cardTitle { font-size:18px; font-weight:700; letter-spacing:-0.3px; }
        QLabel#cardDescription { color:%5; font-size:14px; line-height:1.5; }
        QLabel#muted { color:%5; font-size:13px; }
        QLabel#caption { color:%5; font-size:11px; }
        QLabel#rowTitle { font-size:14px; font-weight:600; }
        QLabel#titleIcon { background:%6; border-radius:17px; }
        QFrame#divider { background:%4; border:0; }
        QFrame#topbar { background:%3; border:1px solid %4; border-radius:16px; }
        QFrame#toolCard { background:%3; border:1px solid %4; border-radius:19px; }
        QFrame#toolCard:hover { border:1px solid #a5c4ff; }
        QLabel#categoryBadge { background:%6; color:%7; font-size:9px; font-weight:700; padding:5px 8px; border-radius:8px; }
        QFrame#contextPanel { background:%3; border:1px solid %4; border-radius:20px; }
        QFrame#connectionRow { background:%1; border:1px solid %4; border-radius:13px; }
        QLabel#connectionDetail { background:%1; border:1px solid %4; border-radius:12px; padding:18px; color:%5; }
        QFrame#tipCard { background:%6; border:1px solid %4; border-radius:20px; }
        QPushButton { background:%3; border:1px solid %4; border-radius:10px; padding:10px 14px; min-height:20px; font-weight:500; }
        QPushButton:hover { border-color:#a5c4ff; background:%6; color:%7; }
        QPushButton:pressed { background:#d7e6ff; }
        QPushButton:disabled { color:%5; border-color:%4; }
        QPushButton#nav { background:transparent; border:0; border-radius:12px; padding:14px 12px; text-align:left; font-weight:500; font-size:15px; }
        QPushButton#nav:checked { background:%6; color:%7; font-weight:700; }
        QPushButton#nav:hover { background:%6; }
        QPushButton#primary { background:qlineargradient(x1:0,y1:0,x2:1,y2:1,stop:0 #1475ff,stop:1 #0752de); color:white; border:1px solid #0865ed; font-weight:600; padding:12px 16px; }
        QPushButton#primary:hover { background:#0752de; color:white; }
        QPushButton#primary:disabled { background:%6; color:%5; border-color:%4; }
        QPushButton#quiet { background:transparent; color:%7; border-color:%4; }
        QPushButton#compact { padding:4px; border-radius:8px; color:%5; }
        QPushButton#compact::menu-indicator { image:none; width:0; }
        QPushButton#cardAction { padding:7px 14px; color:%7; background:transparent; font-size:12px; font-weight:600; }
        QPushButton#danger { color:#dd3f50; border:0; background:transparent; text-align:left; padding:14px 10px; }
        QPushButton#danger:hover { background:#fff0f2; }
        QLineEdit,QPlainTextEdit,QTextBrowser { background:%3; border:1px solid %4; border-radius:12px; padding:11px 13px; selection-background-color:#dce9ff; selection-color:#0752de; }
        QLineEdit:focus,QPlainTextEdit:focus { border-color:#70a6ff; }
        QComboBox { background:%3; border:1px solid %4; border-radius:10px; padding:10px 12px; min-height:20px; }
        QComboBox QAbstractItemView { background:%3; color:%2; selection-background-color:%6; border:1px solid %4; }
        QTreeWidget#projects { background:transparent; border:0; padding:0; font-size:13px; outline:0; selection-background-color:%6; selection-color:%7; }
        QTreeWidget#projects::item { padding:8px 3px; border-radius:8px; min-height:20px; }
        QTreeWidget#projects::item:selected { background:%6; color:%7; }
        QTreeWidget#projects::item:hover { background:%1; }
        QTreeWidget#projects::branch { background:transparent; }
        QTabWidget::pane { border:0; padding-top:16px; }
        QTabBar::tab { padding:10px 13px; margin-right:3px; border:0; border-radius:9px; color:%5; font-size:12px; }
        QTabBar::tab:selected { background:#0865ed; color:white; font-weight:600; }
        QTabBar::tab:hover:!selected { background:%6; color:%7; }
        QScrollArea { border:0; background:transparent; }
        QScrollBar:vertical { border:0; background:transparent; width:7px; margin:3px 0; }
        QScrollBar::handle:vertical { background:%4; min-height:32px; border-radius:3px; }
        QScrollBar::add-line:vertical,QScrollBar::sub-line:vertical { height:0; }
        QScrollBar::add-page:vertical,QScrollBar::sub-page:vertical { background:transparent; }
        QScrollArea#chatHistory { background:transparent; border:0; }
        QFrame#assistantBubble { background:%3; border:1px solid %4; border-radius:18px; }
        QFrame#userBubble { background:%6; border:1px solid %4; border-radius:18px; }
        QLabel#messageAuthor { font-size:10px; font-weight:700; letter-spacing:1px; color:%7; }
        QLabel#messageBody { font-size:15px; }
        QFrame#codeBlock { background:%1; border:1px solid %4; border-radius:12px; }
        QLabel#codeText { font-family:Consolas; font-size:13px; }
        QFrame#composer { background:%3; border:1px solid %4; border-radius:18px; }
        QLineEdit#chatInput { background:transparent; border:0; padding:8px; font-size:15px; }
        QPushButton#attachment { text-align:left; background:%6; border:1px solid %4; color:%7; }
        QLabel#mobileState { font-size:16px; font-weight:600; color:%7; }
        QLabel#mobilePairing { font-size:14px; color:%5; line-height:1.5; }
        QFrame#qrCard { background:white; border:1px solid %4; border-radius:18px; }
        QLabel#mobileQr { color:#697991; background:#f7f9fd; border-radius:12px; font-size:14px; }
        QLabel#qrCaption { color:#697991; font-size:11px; }
        QFrame#homeHero { background:qlineargradient(x1:0,y1:0,x2:1,y2:1,stop:0 %6,stop:1 %3); border:1px solid %4; border-radius:22px; }
        QLabel[metric="true"] { font-size:29px; font-weight:700; padding-top:8px; }
        QLabel#keyBadge { color:%5; background:%1; padding:6px 10px; border-radius:8px; font-size:11px; font-weight:600; }
        QLabel#keyBadge[state="working"] { color:#14815b; background:#e6f6ee; }
        QLabel#keyBadge[state="limited"] { color:#986510; background:#fff2d4; }
        QLabel#keyBadge[state="error"] { color:#bc344c; background:#ffebef; }
        QTableWidget { background:%3; alternate-background-color:%1; border:1px solid %4; border-radius:12px; gridline-color:%4; selection-background-color:%6; selection-color:%7; padding:6px; }
        QTableWidget::item { padding:10px; border-bottom:1px solid %4; }
        QHeaderView::section { background:%1; color:%5; border:0; padding:13px 10px; font-size:12px; font-weight:600; }
        QDialog,QMessageBox { background:%3; }
        QMenu { background:%3; border:1px solid %4; border-radius:10px; padding:6px; }
        QMenu::item { padding:10px 18px; border-radius:6px; }
        QMenu::item:selected { background:%6; color:%7; }
    )QSS").arg(bg,fg,panel,border,muted,soft,blue));
}
