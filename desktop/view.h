#pragma once
#include <QtWidgets>
#include <QJsonObject>
#include <QJsonArray>
#include "domain.h"

struct FieldSpec {
    QString key,label,value;
    bool secret=false,multiline=false;
    QStringList choices;
};
struct RowAction {QString id,label;};

// View owns widgets and exposes user intentions. No HTTP, database or domain mutations.
class MainView final:public QMainWindow {
    Q_OBJECT
    QTreeWidget* tree;
    QStackedWidget* pages;
    QLabel* status;
    QScrollArea* transcript=nullptr;
    QWidget* messagesCanvas;
    QVBoxLayout* messagesLayout;
    QLabel* chatEmpty;
    QList<QFrame*> bubbles;
    QLineEdit* input;
    QPushButton* send;
    QLabel* chatTitle;
    QWidget* overview;
    QTabWidget* connections;
    QTabWidget* settings;
    QTableWidget* keys;
    QTableWidget* notes;
    QCalendarWidget* noteCalendar;
    QLabel* notebookTasks;
    QJsonArray notebookRows, academicRows;
    void renderNotebookDay();
    QTableWidget* alerts;
    QTableWidget* files;
    QTreeWidget* activity;
    QLabel* mobileQr;
    QLabel* mobilePairing;
    QTableWidget* mobileDevices;
    QHash<QString,QLabel*> stateLabels;
    bool dark=false;
    bool allowClose=false;
    QPointer<QDialog> alertsDialog;
    QList<QPushButton*> navigation;
    QWidget* dataPage(const QString& title,QTableWidget*& table,const QStringList& headers);
    QWidget* actionPanel(const QString& id,const QString& description,const QList<RowAction>& actions);
    void applyTheme();
    void layoutBubbles();
    void addAttachment(const QString& path,const QString& label,bool image=false);
protected:
    void closeEvent(QCloseEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;
public:
    explicit MainView(QWidget* parent=nullptr);
    void finishShutdown();
    void setCatalog(const QJsonObject& catalog,const QString& selected);
    void showChat(const QJsonObject& chat);
    void appendMessage(const QString& role,const QString& content);
    void setLastResponseTime(int milliseconds);
    void showPage(int index);
    int activePage() const{return pages->currentIndex();}
    void setSending(bool busy);
    void setInput(const QString& text);
    void setDark(bool value);
    void setChatBusy(bool value);
    void setStatus(const QJsonObject& data);
    void setConnection(const QString& id,const QString& text);
    void setMobileState(const QJsonObject& state);
    void setMobilePairing(const QJsonObject& pairing);
    void setMobileQr(QByteArray bytes);
    void setMobileDevices(const QJsonArray& rows);
    void showImage(QByteArray bytes);
    void saveFile(const QString& name,std::function<void(QString)> selected);
    void setKeys(const QJsonArray& rows);
    void setNotes(const QJsonArray& rows);
    void setNotebookTasks(const QJsonArray& rows);
    void setAlerts(const QJsonArray& rows,bool routineEnabled=false);
    void showTaskPlan(const QJsonObject& data);
    void setFiles(const QJsonArray& rows);
    void showAttachments(const QJsonObject& response);
    void showUsage(const QJsonObject& data);
    void showInformation(const QString& title,const QString& message);
    void showError(const QString& message);
    void editForm(const QString& title,const QList<FieldSpec>& fields,std::function<void(QJsonObject)> accepted,
                  const QString& alternateAction={});
    void chooseFile(std::function<void(QString)> selected,const QString& filter);
    void confirm(const QString& title,const QString& message,std::function<void()> accepted);
signals:
    void intent(QString action,QJsonObject payload);
};
