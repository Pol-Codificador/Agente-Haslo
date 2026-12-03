#include "controller.h"
#include "model.h"
#include "audit.h"
#include <QLockFile>
#include <QProcess>
#include <QStandardPaths>
#include <QDir>
#include <QFileInfo>
#include <QTimer>
#include <QTcpSocket>

int main(int argc,char** argv){
    QApplication app(argc,argv);app.setStyle("Fusion");QApplication::setApplicationName("Haslo");QApplication::setOrganizationName("Haslo");
    app.setWindowIcon(QIcon(":/haslo/icon.ico"));
    QLockFile lock(QDir::tempPath()+"/haslo-desktop.lock");lock.setStaleLockTime(0);
    if(!lock.tryLock()){QMessageBox::information(nullptr,"Haslo","Haslo ya está abierto.");return 0;}
    // The process is owned by this scope; closing the app terminates only its own child.
    QProcess backend;
    QTcpSocket probe;probe.connectToHost("127.0.0.1",8000);
    if(!probe.waitForConnected(300)){
        const auto packaged=QCoreApplication::applicationDirPath()+"/backend/HasloBackend.exe";
        if(QFileInfo::exists(packaged)){backend.setProgram(packaged);}
        else {
            const QString root=QString::fromUtf8(HASLO_SOURCE_DIR);
            backend.setProgram(root+"/.venv/Scripts/python.exe");
            backend.setWorkingDirectory(root);
            backend.setArguments({"-m","agent_core.server"});
        }
        backend.setStandardOutputFile(QDir::tempPath()+"/haslo-backend.log",QIODevice::Append);
        backend.setStandardErrorFile(QDir::tempPath()+"/haslo-backend.log",QIODevice::Append);
        backend.start();
        if(!backend.waitForStarted(3000)){QMessageBox::critical(nullptr,"Haslo","No se pudo iniciar el backend. Revisa la instalación.");return 1;}
        bool ready=false;
        for(int i=0;i<60&&!ready;++i){QTcpSocket test;test.connectToHost("127.0.0.1",8000);ready=test.waitForConnected(300);if(!ready)QThread::msleep(200);}
        if(!ready){backend.terminate();QMessageBox::critical(nullptr,"Haslo","El servicio no respondió. Revisa haslo-backend.log en la carpeta temporal.");return 1;}
    }
    probe.disconnectFromHost();
    auto model=createBackend();MainView view;MainController controller(*model,view);view.show();
    QObject::connect(&app,&QCoreApplication::aboutToQuit,&backend,[&backend]{if(backend.state()!=QProcess::NotRunning){backend.terminate();if(!backend.waitForFinished(3000))backend.kill();}});
    return app.exec();
}
