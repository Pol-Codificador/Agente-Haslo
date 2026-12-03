#include "view.h"
#include <QJsonDocument>
#include <QScrollBar>

namespace {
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
    else if(name=="tools"){for(int y:{5,18})for(int x:{5,18})p.drawRoundedRect(QRectF(x,y,9,9),1,1);}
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
    const QStringList titles={"Inicio","Chats","Herramientas","Conexiones","Configuración"};
    auto* group=new QButtonGroup(this);group->setExclusive(true);
    const QStringList navIcons={"home","chat","tools","connections","settings"};
    for(int i=0;i<titles.size();++i){auto* b=button(titles[i]);b->setIcon(QIcon(lineIcon(navIcons[i])));b->setIconSize(QSize(23,23));b->setCheckable(true);b->setObjectName("nav");group->addButton(b,i);navigation.append(b);nav->addWidget(b);if(i==2)b->setChecked(true);connect(b,&QPushButton::clicked,this,[this,i]{showPage(i);emit intent("navigate",{{"index",i}});});}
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
    for(const auto& entry:QList<QPair<QString,int>>{{"Ir a mis chats  →",1},{"Explorar herramientas",2},{"Administrar conexiones",3}}){auto* b=button(entry.first);b->setObjectName(entry.second==1?"primary":"quiet");shortcuts->addWidget(b);connect(b,&QPushButton::clicked,this,[this,entry]{showPage(entry.second);emit intent("navigate",{{"index",entry.second}});});}
    shortcuts->addStretch();heroBox->addLayout(shortcuts);home->addWidget(hero);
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
    auto* workspace=new QWidget;auto* workspaceBox=new QHBoxLayout(workspace);workspaceBox->setContentsMargins(0,0,0,0);auto* center=new QVBoxLayout;workspaceBox->addLayout(center,1);
    auto* toolsHeader=new QHBoxLayout;toolsHeader->setSpacing(14);auto* titleIcon=new QLabel;titleIcon->setPixmap(lineIcon("tools"));titleIcon->setAlignment(Qt::AlignCenter);titleIcon->setFixedSize(58,58);titleIcon->setObjectName("titleIcon");toolsHeader->addWidget(titleIcon);auto* titleStack=new QVBoxLayout;titleStack->setSpacing(4);toolsHeading=new QLabel("Herramientas");toolsHeading->setObjectName("heading");titleStack->addWidget(toolsHeading);auto* subtitle=new QLabel("Explora y elige cómo quieres trabajar hoy.");subtitle->setObjectName("muted");titleStack->addWidget(subtitle);toolsHeader->addLayout(titleStack,1);search=new QLineEdit;search->setPlaceholderText("Buscar herramientas…");search->setFixedWidth(240);search->setMinimumHeight(24);toolsHeader->addWidget(search);center->addLayout(toolsHeader);center->addSpacing(14);
    toolsTabs=new QTabWidget;toolsTabs->setDocumentMode(true);for(const auto& name:QStringList{"Todas","Académicas","Archivos","Computadora","Memoria","Automatizaciones"})toolsTabs->addTab(new QWidget,name);toolsTabs->setMaximumHeight(45);toolsTabs->setCurrentIndex(1);center->addWidget(toolsTabs);
    auto* scroll=new QScrollArea;scroll->setWidgetResizable(true);scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);cards=new QWidget;cards->setObjectName("cardsCanvas");toolGrid=new QGridLayout(cards);toolGrid->setContentsMargins(4,10,4,6);toolGrid->setSpacing(14);scroll->setWidget(cards);center->addWidget(scroll,1);
    auto* memoryActions=new QHBoxLayout;for(const auto& pair:QList<RowAction>{{"notes.list","Mis notas"},{"alerts.list","Automatizaciones"},{"files.list","Archivos"},{"monitors","Monitores"}}){auto* b=button(pair.label);b->setObjectName("quiet");memoryActions->addWidget(b);connect(b,&QPushButton::clicked,this,[this,pair]{emit intent(pair.id,{});});}center->addLayout(memoryActions);
    auto* right=new QWidget;right->setFixedWidth(285);auto* rightBox=new QVBoxLayout(right);rightBox->setContentsMargins(4,0,0,0);rightBox->setSpacing(18);
    auto* connectionCard=new QFrame;connectionCard->setObjectName("contextPanel");auto* connectionBox=new QVBoxLayout(connectionCard);connectionBox->setContentsMargins(20,22,20,20);connectionBox->setSpacing(14);
    auto* rightTitle=new QLabel("Conexiones");rightTitle->setObjectName("subheading");connectionBox->addWidget(rightTitle);
    const QHash<QString,QString> channelNames={{"google","Google"},{"dutic","DUTIC"},{"whatsapp","WhatsApp"},{"telegram","Telegram"}};
    for(const auto& id:QStringList{"google","dutic","whatsapp","telegram"}){auto* row=new QFrame;row->setObjectName("connectionRow");auto* rowBox=new QHBoxLayout(row);rowBox->setContentsMargins(12,12,12,12);auto* icon=new QLabel;icon->setPixmap(lineIcon(id=="google"?"calendar":id=="dutic"?"classroom":"chat"));icon->setFixedSize(32,32);rowBox->addWidget(icon);auto* labels=new QVBoxLayout;labels->setSpacing(4);auto* title=new QLabel(channelNames[id]);title->setObjectName("rowTitle");labels->addWidget(title);auto* state=new QLabel("Sin consultar");state->setObjectName("muted");connectionTiles[id]=state;labels->addWidget(state);rowBox->addLayout(labels,1);connectionBox->addWidget(row);}
    connectionsSummary=new QLabel;connectionsSummary->hide();auto* manage=button("Administrar conexiones  →");manage->setObjectName("quiet");connectionBox->addWidget(manage);connect(manage,&QPushButton::clicked,this,[this]{showPage(3);emit intent("connections.refresh",{});});rightBox->addWidget(connectionCard);
    auto* tipCard=new QFrame;tipCard->setObjectName("tipCard");auto* tipBox=new QVBoxLayout(tipCard);tipBox->setContentsMargins(22,24,22,24);tipBox->setSpacing(14);auto* tip=new QLabel("Organiza tu semana");tip->setObjectName("subheading");tipBox->addWidget(tip);auto* desc=new QLabel("Tus clases, tareas y fechas importantes en un solo lugar. Dale espacio a lo que importa.");desc->setObjectName("muted");desc->setWordWrap(true);tipBox->addWidget(desc);auto* weekly=button("Consultar pendientes  →");weekly->setObjectName("primary");tipBox->addWidget(weekly);connect(weekly,&QPushButton::clicked,this,[this]{emit intent("tool.prompt",{{"prompt","Revisa mis pendientes de Classroom y DUTIC para esta semana."}});});rightBox->addWidget(tipCard);rightBox->addStretch();workspaceBox->setSpacing(20);workspaceBox->addWidget(right);pages->addWidget(workspace);
    connections=new QTabWidget;
    connections->addTab(actionPanel("whatsapp","Vincula tu teléfono con un código QR.",{{"wa.qr","Generar QR"},{"wa.restart","Reconectar"},{"wa.disconnect","Desconectar"},{"wa.access","Acceso"},{"help.wa","Ayuda"}}),"WhatsApp");
    qr=new QLabel;qr->setAlignment(Qt::AlignCenter);qr->setMaximumHeight(330);qobject_cast<QVBoxLayout*>(connections->widget(0)->layout())->insertWidget(1,qr);
    connections->addTab(actionPanel("telegram","Conecta un bot de Telegram.",{{"tg.configure","Configurar"},{"tg.authorize","Autorizar chat"},{"tg.restart","Reiniciar"},{"tg.delete","Eliminar"},{"help.tg","Ayuda"}}),"Telegram");
    connections->addTab(actionPanel("google","Autoriza Classroom, Drive y Calendar.",{{"google.upload","Cargar JSON OAuth"},{"google.connect","Autorizar"},{"google.disconnect","Desconectar"},{"google.delete","Eliminar"},{"google.profile","Perfil"},{"help.google","Ayuda"}}),"Google");
    connections->addTab(actionPanel("dutic","Sincroniza tu calendario privado iCal.",{{"dutic.configure","Configurar URL"},{"dutic.delete","Eliminar"},{"help.dutic","Ayuda"}}),"DUTIC");pages->addWidget(connections);

    settings=new QTabWidget;auto* keyPage=dataPage("Claves API",keys,{"Nombre","Proveedor","Clave","Estado","Modelos","Acciones"});keys->setObjectName("apiKeys");
    auto* keyBox=qobject_cast<QVBoxLayout*>(keyPage->layout());auto* toolsRow=new QHBoxLayout;
    auto* hint=new QLabel("Administra tus proveedores sin interrumpir tus conversaciones.");hint->setObjectName("muted");hint->setWordWrap(true);toolsRow->addWidget(hint,1);
    auto* addKey=button("+  Agregar clave");addKey->setObjectName("primary");toolsRow->addWidget(addKey);connect(addKey,&QPushButton::clicked,this,[this]{emit intent("keys.add",{});});keyBox->insertLayout(1,toolsRow);
    auto* safety=new QLabel("Las claves se muestran ocultas. Usa el menú de cada fila para comprobar, editar o copiar.");safety->setObjectName("caption");safety->setWordWrap(true);keyBox->addWidget(safety);settings->addTab(keyPage,"Claves API");
    settings->addTab(actionPanel("models","Preferencias y consumo real reportado.",{{"models.select","Seleccionar modelo"},{"models.usage","Ver consumo"},{"web.preferences","Generación web"},{"privacy","Privacidad"}}),"Modelos y preferencias");pages->addWidget(settings);
    notes=nullptr;alerts=nullptr;files=nullptr;activity=nullptr;
    connect(search,&QLineEdit::textChanged,this,[this]{redrawTools();});connect(toolsTabs,&QTabWidget::currentChanged,this,[this]{redrawTools();});
    setWindowIcon(QIcon(":/haslo/icon.ico"));applyTheme();showPage(0);
}
QWidget* MainView::actionPanel(const QString& id,const QString& description,const QList<RowAction>& actions){
    auto* w=new QWidget;auto* l=new QVBoxLayout(w);l->setContentsMargins(4,16,4,8);l->setSpacing(20);
    auto* card=new QFrame;card->setObjectName("contextPanel");auto* cardBox=new QVBoxLayout(card);cardBox->setContentsMargins(28,28,28,28);cardBox->setSpacing(20);
    auto* header=new QHBoxLayout;auto* icon=new QLabel;icon->setPixmap(lineIcon(id=="google"?"calendar":id=="dutic"?"classroom":"connections"));icon->setAlignment(Qt::AlignCenter);icon->setObjectName("titleIcon");icon->setFixedSize(58,58);header->addWidget(icon);auto* title=new QLabel(description);title->setObjectName("subheading");title->setWordWrap(true);header->addWidget(title,1);cardBox->addLayout(header);
    auto* state=new QLabel(id=="models"?"Elige cómo trabaja Haslo, consulta el consumo registrado y administra tus preferencias de privacidad.":"Consultando el estado de la conexión…");state->setObjectName("connectionDetail");state->setWordWrap(true);stateLabels[id]=state;cardBox->addWidget(state);
    auto* grid=new QGridLayout;grid->setSpacing(12);int i=0;for(const auto& a:actions){auto* b=button(a.label);b->setObjectName(i==0?"primary":a.id.contains("delete")||a.id.contains("disconnect")?"danger":"quiet");grid->addWidget(b,i/3,i%3);++i;connect(b,&QPushButton::clicked,this,[this,a]{emit intent(a.id,{});});}cardBox->addLayout(grid);l->addWidget(card);l->addStretch();return w;
}
QWidget* MainView::dataPage(const QString& title,QTableWidget*& table,const QStringList& headers){
    auto* page=new QWidget;auto* box=new QVBoxLayout(page);auto* label=new QLabel(title);label->setObjectName("heading");box->addWidget(label);auto* search=new QLineEdit;search->setPlaceholderText("Buscar…");box->addWidget(search);table=new QTableWidget;table->setColumnCount(headers.size());table->setHorizontalHeaderLabels(headers);table->horizontalHeader()->setSectionResizeMode(QHeaderView::Stretch);table->setSelectionBehavior(QAbstractItemView::SelectRows);table->setSelectionMode(QAbstractItemView::SingleSelection);table->setEditTriggers(QAbstractItemView::NoEditTriggers);table->verticalHeader()->hide();table->verticalHeader()->setDefaultSectionSize(66);table->horizontalHeader()->setMinimumHeight(48);table->setShowGrid(false);table->setAlternatingRowColors(true);table->setWordWrap(false);table->setTextElideMode(Qt::ElideRight);box->setSpacing(16);box->setContentsMargins(4,16,4,8);search->setPlaceholderText("Buscar en la tabla…");box->addWidget(table,1);connect(search,&QLineEdit::textChanged,table,[table](const QString& text){for(int r=0;r<table->rowCount();++r){bool match=false;for(int c=0;c<table->columnCount();++c)if(table->item(r,c)&&table->item(r,c)->text().contains(text,Qt::CaseInsensitive))match=true;table->setRowHidden(r,!match);}});return page;
}
void MainView::setTools(std::vector<haslo::Tool> items){tools=std::move(items);redrawTools();}
void MainView::redrawTools(){
    for(int row=0;row<toolGrid->rowCount();++row)toolGrid->setRowStretch(row,0);
    while(auto* item=toolGrid->takeAt(0)){if(item->widget())item->widget()->deleteLater();delete item;}
    int n=0;const auto category=toolsTabs->tabText(toolsTabs->currentIndex());
    const QHash<QString,QString> descriptions={{"get_classroom_pending","Revisa tus tareas, fechas de entrega y novedades de tus cursos."},{"get_dutic_events","Consulta clases, evaluaciones y eventos de tu calendario DUTIC."},{"get_calendar_schedule","Organiza tus compromisos y encuentra espacio para lo importante."},{"analyze_pdf_with_gemini","Obtén resúmenes, ideas clave y respuestas sobre tus documentos."},{"download_classroom_attachment","Encuentra y descarga guías, prácticas y materiales de tus cursos."},{"set_pc_or_task_alert","Programa avisos y deja que Haslo te recuerde lo importante."}};
    const QHash<QString,QString> colors={{"Académicas","#16a36a"},{"Archivos","#8454df"},{"Computadora","#0968f4"},{"Memoria","#8755df"},{"Automatizaciones","#e59a22"}};
    for(const auto& tool:tools){
        if(category!="Todas"&&category!=tool.category)continue;
        if(!(tool.title+" "+tool.description).contains(search->text(),Qt::CaseInsensitive))continue;
        auto* card=new QFrame;card->setObjectName("toolCard");
        auto* shadow=new QGraphicsDropShadowEffect(card);shadow->setBlurRadius(20);shadow->setOffset(0,4);shadow->setColor(QColor(25,50,100,14));card->setGraphicsEffect(shadow);
        auto* l=new QVBoxLayout(card);l->setContentsMargins(20,18,20,16);l->setSpacing(10);
        auto* top=new QHBoxLayout;top->setSpacing(14);auto* icon=new QLabel;icon->setFixedSize(54,54);icon->setAlignment(Qt::AlignCenter);const auto color=colors.value(tool.category,"#0968f4");QColor tileColor(color);tileColor.setAlpha(22);icon->setStyleSheet("background:"+tileColor.name(QColor::HexArgb)+";border-radius:15px;");icon->setPixmap(lineIcon(tool.id,QColor(color)));top->addWidget(icon,0,Qt::AlignTop);auto* copy=new QVBoxLayout;copy->setSpacing(6);
        auto* title=new QLabel(tool.title);title->setObjectName("cardTitle");title->setWordWrap(true);copy->addWidget(title);
        auto* desc=new QLabel(descriptions.value(tool.id,tool.description));desc->setObjectName("cardDescription");desc->setWordWrap(true);copy->addWidget(desc);top->addLayout(copy,1);l->addLayout(top);l->addStretch(1);
        auto* footer=new QHBoxLayout;auto* badge=new QLabel(tool.category.toUpper());badge->setObjectName("categoryBadge");footer->addWidget(badge,0,Qt::AlignLeft);footer->addStretch();auto* open=button("Abrir  →");open->setObjectName("cardAction");footer->addWidget(open);l->addLayout(footer);
        connect(open,&QPushButton::clicked,this,[this,tool]{emit intent("tool.prompt",{{"prompt",tool.prompt}});});
        card->setMinimumHeight(176);card->setMaximumHeight(196);toolGrid->addWidget(card,n/2,n%2);++n;
    }
    toolGrid->setColumnStretch(0,1);toolGrid->setColumnStretch(1,1);toolGrid->setRowStretch((n+1)/2,1);
    if(toolsHeading)toolsHeading->setText("Herramientas");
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
    for(const auto& v:chat["messages"].toArray()){auto m=v.toObject();appendMessage(m["role"].toString(),m["content"].toString());const auto meta=QJsonDocument::fromJson(m["meta"].toString().toUtf8()).object();showAttachments(meta);}
    chatEmpty->setVisible(chat["messages"].toArray().isEmpty());showPage(1);layoutBubbles();
}
void MainView::appendMessage(const QString& role,const QString& text){
    chatEmpty->hide();const bool user=role=="user";
    auto* bubble=new QFrame;bubble->setObjectName(user?"userBubble":"assistantBubble");
    if(user)bubble->setProperty("preferredWidth",qMax(180,QFontMetrics(QFont("Segoe UI",11)).horizontalAdvance(text.section('\n',0,0))+48));
    auto* box=new QVBoxLayout(bubble);box->setContentsMargins(20,16,20,18);box->setSpacing(8);
    auto* author=new QLabel(user?"TÚ":"HASLO");author->setObjectName("messageAuthor");box->addWidget(author);
    QTextDocument document;document.setDefaultFont(QFont("Segoe UI",11));
    auto safeText=text;safeText.remove(QRegularExpression("!\\[[^\\]]*\\]\\([^)]*\\)"));
    document.setMarkdown(safeText,QTextDocument::MarkdownNoHTML);
    auto* body=new QLabel(document.toHtml());body->setObjectName("messageBody");body->setWordWrap(true);body->setTextInteractionFlags(Qt::TextSelectableByMouse|Qt::LinksAccessibleByMouse);body->setOpenExternalLinks(false);
    connect(body,&QLabel::linkActivated,this,[this](QString url){emit intent("open.link",{{"url",url}});});box->addWidget(body);
    messagesLayout->insertWidget(messagesLayout->count()-1,bubble,0,user?Qt::AlignRight:Qt::AlignLeft);bubbles.append(bubble);layoutBubbles();
    QTimer::singleShot(0,this,[this]{transcript->verticalScrollBar()->setValue(transcript->verticalScrollBar()->maximum());});
}
void MainView::layoutBubbles(){
    const int available=qMax(300,transcript->viewport()->width()-48);
    for(auto* bubble:bubbles){int width=qMin(820,int(available*0.87));if(bubble->property("preferredWidth").isValid())width=qMin(width,bubble->property("preferredWidth").toInt());bubble->setFixedWidth(width);}
}
void MainView::resizeEvent(QResizeEvent* event){QMainWindow::resizeEvent(event);if(transcript)layoutBubbles();}
void MainView::showPage(int index){pages->setCurrentIndex(index);if(index>=0&&index<navigation.size())navigation[index]->setChecked(true);}
void MainView::closeEvent(QCloseEvent* event){event->ignore();emit intent("shutdown",{});}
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
    if(events.isEmpty()){auto* empty=new QLabel("Todo listo para empezar. Abre un chat o explora tus herramientas.");empty->setObjectName("muted");empty->setWordWrap(true);layout->addWidget(empty);}
    for(int i=0;i<qMin(5,events.size());++i){const auto event=events[i].toObject();auto* row=new QFrame;row->setObjectName("connectionRow");auto* l=new QVBoxLayout(row);l->setContentsMargins(16,12,16,12);auto* title=new QLabel(event["title"].toString());title->setTextFormat(Qt::PlainText);title->setWordWrap(true);title->setObjectName("rowTitle");l->addWidget(title);auto* detail=new QLabel(event["detail"].toString().left(220));detail->setTextFormat(Qt::PlainText);detail->setWordWrap(true);detail->setObjectName("caption");l->addWidget(detail);layout->addWidget(row);}
    if(files)populate(files,data["generated_projects"].toArray(),{"name","format","path"});
}
void MainView::setConnection(const QString& id,const QString& text){
    if(stateLabels.contains(id))stateLabels[id]->setText(text);
    if(!connectionTiles.contains(id))return;
    auto first=text.section('\n',0,0).trimmed();
    const QHash<QString,QString> labels={{"connected","Conectado"},{"disconnected","Desconectado"},{"connecting","Conectando…"},{"stopped","Detenido"},{"qr","Esperando QR"},{"syncing","Sincronizando…"},{"idle","Sin configurar"},{"running","Activo"},{"error","Revisar conexión"}};
    first=labels.value(first,first);const auto lowered=first.toLower();
    const bool active=lowered=="conectado"||lowered=="autorizado"||lowered.contains("calendario configurado")||lowered=="activo";
    connectionTiles[id]->setText(QString("<span style='color:%1'>●</span>  %2").arg(active?"#16a36a":"#97a3b9",first.toHtmlEscaped()));
    connectionTiles[id]->setToolTip(text);
}
void MainView::setQr(QByteArray bytes){QPixmap image;image.loadFromData(bytes);qr->setPixmap(image.scaled(290,290,Qt::KeepAspectRatio,Qt::SmoothTransformation));}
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
    if(notesDialog)notesDialog->close();
    auto* d=new QDialog(this);notesDialog=d;d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Memoria");d->resize(850,500);auto* l=new QVBoxLayout(d);QTableWidget* table=nullptr;l->addWidget(dataPage("Segundo Cerebro",table,{"Tema","Contenido","Etiquetas"}));populate(table,rows,{"topic","content","tags"});
    auto* add=button("Guardar nota");l->addWidget(add);connect(add,&QPushButton::clicked,this,[this]{emit intent("notes.add",{});});auto* remove=button("Eliminar seleccionada");l->addWidget(remove);connect(remove,&QPushButton::clicked,this,[this,table]{if(table->currentRow()>=0)emit intent("notes.delete",table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject());});d->open();
}
void MainView::setAlerts(const QJsonArray& rows){
    if(alertsDialog)alertsDialog->close();
    auto* d=new QDialog(this);alertsDialog=d;d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Automatizaciones");d->resize(850,500);auto* l=new QVBoxLayout(d);QTableWidget* table=nullptr;l->addWidget(dataPage("Vigilantes y recordatorios",table,{"Tipo","Detalle","Estado"}));populate(table,rows,{"condition_type","detail","status"});auto* add=button("Crear automatización");l->addWidget(add);connect(add,&QPushButton::clicked,this,[this]{emit intent("alerts.add",{});});auto* remove=button("Cancelar seleccionada");l->addWidget(remove);connect(remove,&QPushButton::clicked,this,[this,table]{if(table->currentRow()>=0)emit intent("alerts.delete",table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject());});d->open();
}
void MainView::setFiles(const QJsonArray& rows){
    auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle("Archivos generados");d->resize(900,550);auto* l=new QVBoxLayout(d);QTableWidget* table=nullptr;l->addWidget(dataPage("Tus archivos",table,{"Nombre","Formato","Carpeta"}));populate(table,rows,{"name","ext","folder"});auto* open=button("Descargar archivo");l->addWidget(open);connect(open,&QPushButton::clicked,this,[this,table]{if(table->currentRow()>=0)emit intent("files.open",table->item(table->currentRow(),0)->data(Qt::UserRole).toJsonObject());});d->open();
}
void MainView::addAttachment(const QString& path,const QString& label){
    if(bubbles.isEmpty())return;
    auto* button=new QPushButton(label);button->setObjectName("attachment");button->setIcon(QIcon(lineIcon("materials")));button->setCursor(Qt::PointingHandCursor);
    qobject_cast<QVBoxLayout*>(bubbles.last()->layout())->addWidget(button);
    connect(button,&QPushButton::clicked,this,[this,path]{emit intent("open.link",{{"url",QUrl::fromLocalFile(path).toString()}});});
}
void MainView::showAttachments(const QJsonObject& response){
    for(const auto& image:response["images"].toArray())addAttachment(image.toString(),"Abrir captura adjunta");
    for(const auto& file:response["files"].toArray())addAttachment(file.toString(),QFileInfo(file.toString()).fileName());
}
void MainView::showInformation(const QString& title,const QString& message){auto* d=new QMessageBox(QMessageBox::Information,title,message,QMessageBox::Ok,this);d->setAttribute(Qt::WA_DeleteOnClose);d->open();}
void MainView::showError(const QString& message){showInformation("No se pudo completar",message);}
void MainView::editForm(const QString& title,const QList<FieldSpec>& fields,std::function<void(QJsonObject)> accepted){
    auto* d=new QDialog(this);d->setAttribute(Qt::WA_DeleteOnClose);d->setWindowTitle(title);d->setMinimumWidth(500);auto* layout=new QFormLayout(d);QHash<QString,QWidget*> inputs;
    for(const auto& field:fields){QWidget* w=nullptr;if(!field.choices.isEmpty()){auto* combo=new QComboBox;combo->addItems(field.choices);combo->setCurrentText(field.value);w=combo;}else if(field.multiline){auto* text=new QPlainTextEdit(field.value);w=text;}else{auto* text=new QLineEdit(field.value);if(field.secret)text->setEchoMode(QLineEdit::Password);w=text;}inputs[field.key]=w;layout->addRow(field.label,w);}
    auto* buttons=new QDialogButtonBox(QDialogButtonBox::Save|QDialogButtonBox::Cancel);layout->addRow(buttons);connect(buttons,&QDialogButtonBox::rejected,d,&QDialog::reject);connect(buttons,&QDialogButtonBox::accepted,d,[d,inputs,accepted]{QJsonObject result;for(auto it=inputs.begin();it!=inputs.end();++it){if(auto* w=qobject_cast<QLineEdit*>(it.value()))result[it.key()]=w->text();else if(auto* w=qobject_cast<QPlainTextEdit*>(it.value()))result[it.key()]=w->toPlainText();else if(auto* w=qobject_cast<QComboBox*>(it.value()))result[it.key()]=w->currentText();}try{accepted(result);d->accept();}catch(const std::exception& error){QMessageBox::warning(d,"Revisa los datos",error.what());}});d->open();
}
void MainView::chooseFile(std::function<void(QString)> selected,const QString& filter){const auto file=QFileDialog::getOpenFileName(this,"Selecciona un archivo",{},filter);if(!file.isEmpty())selected(file);}
void MainView::confirm(const QString& title,const QString& message,std::function<void()> accepted){auto* d=new QMessageBox(QMessageBox::Question,title,message,QMessageBox::Yes|QMessageBox::Cancel,this);d->setDefaultButton(QMessageBox::Cancel);d->setAttribute(Qt::WA_DeleteOnClose);connect(d,&QMessageBox::finished,this,[accepted](int result){if(result==QMessageBox::Yes)accepted();});d->open();}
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
        QFrame#composer { background:%3; border:1px solid %4; border-radius:18px; }
        QLineEdit#chatInput { background:transparent; border:0; padding:8px; font-size:15px; }
        QPushButton#attachment { text-align:left; background:%6; border:1px solid %4; color:%7; }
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
