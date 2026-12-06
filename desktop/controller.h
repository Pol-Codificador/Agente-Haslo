#pragma once
#include "backend.h"
#include "view.h"
#include "domain.h"
#include <QTimer>
#include <QSettings>

class MainController final:public QObject {
    Q_OBJECT
    IBackend& model;
    MainView& view;
    QString selected;
    QString outgoingText;
    QJsonObject currentChat,settingsData,statusData;
    QJsonArray keyRows;
    QTimer timer;
    bool pollPending=false;
    bool shuttingDown=false;
    QJsonObject notebookDraft;
    bool catalogReady=false;
    QString syncRevision;
    void watchChanges();
    QString mobilePairUrl;
    void refreshMobile();
    haslo::ChatTask task;
    QHash<QString,std::shared_ptr<haslo::ICommand>> commands;
    void dispatch(const QString& action,const QJsonObject& payload);
    void refresh();
    void refreshConnections();
    void refreshCatalog();
    void editNote(const QJsonObject& note);
    void checkNotebookReminders(const QJsonArray& notes);
    void openChat(const QString& id);
    void send(const QString& text);
    void configureProfile(const QString& extra={},const QString& value={});
    void editKey(const QJsonObject& row={});
    void remove(const QString& title,const QString& path);
public:
    MainController(IBackend& model,MainView& view);
};
