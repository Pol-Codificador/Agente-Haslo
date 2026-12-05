#pragma once
#include <QObject>
#include <QJsonValue>
#include <QJsonObject>
#include <functional>

// Port for dependency inversion. Implementations may use HTTP or an in-memory test double.
class IBackend:public QObject {
    Q_OBJECT
public:
    using Callback=std::function<void(QJsonValue)>;
    using QObject::QObject;
    virtual ~IBackend()=default;
    virtual void request(QString path,QJsonObject body={},QByteArray method="GET",Callback callback={})=0;
    virtual void image(QString path,std::function<void(QByteArray)> callback)=0;
signals:
    void failed(QString message,QString path={});
    void busyChanged(int count);
    void requestFinished();
    void observed(QString operation,qint64 milliseconds);
};
