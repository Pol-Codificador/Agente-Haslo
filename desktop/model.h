#pragma once
#include <QObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QJsonDocument>
#include <QJsonObject>
#include <QJsonArray>
#include <QTimer>
#include <QNetworkProxy>
#include <functional>
#include <stdexcept>
#include "backend.h"

// Model/API adapter: no widget dependencies or visual decisions.
class BackendModel final:public IBackend {
    Q_OBJECT
    QNetworkAccessManager network;
    QUrl baseUrl;
    int pending=0;
public:
    explicit BackendModel(QObject* parent=nullptr,QUrl base=QUrl("http://127.0.0.1:8000")):IBackend(parent),baseUrl(std::move(base)){
        if(baseUrl.scheme()!="http"||!QStringList{"127.0.0.1","localhost","::1"}.contains(baseUrl.host()))throw std::invalid_argument("El backend debe ser local");
        network.setProxy(QNetworkProxy::NoProxy);
    }
    void request(QString path,QJsonObject body={},QByteArray method="GET",Callback callback={}) override {
        if(!path.startsWith('/')||path.startsWith("//")||path.contains('\\')||path.contains("://")){emit failed("Ruta de servicio inválida",path);return;}
        QNetworkRequest req(baseUrl.resolved(QUrl(path)));
        req.setHeader(QNetworkRequest::ContentTypeHeader,"application/json");
        req.setAttribute(QNetworkRequest::RedirectPolicyAttribute,QNetworkRequest::SameOriginRedirectPolicy);
        req.setTransferTimeout(path=="/chat"?680000:path.endsWith("/test")?90000:35000);
        auto* reply=network.sendCustomRequest(req,method,method=="GET"?QByteArray{}:QJsonDocument(body).toJson());
        ++pending;emit busyChanged(pending);
        connect(reply,&QNetworkReply::finished,this,[this,reply,path,callback=std::move(callback)] {
            --pending;emit busyChanged(pending);
            const auto bytes=reply->readAll();
            if(reply->error()!=QNetworkReply::NoError) {
                const auto detail=QJsonDocument::fromJson(bytes).object()["detail"];
                emit failed(detail.isString()?detail.toString():"No se pudo completar la operación ("+QString::number(reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt())+").",path);
            } else {
                QJsonParseError error;const auto document=QJsonDocument::fromJson(bytes,&error);
                if(error.error!=QJsonParseError::NoError)emit failed("El servicio devolvió una respuesta inválida.",path);
                else if(callback){try{callback(document.isArray()?QJsonValue(document.array()):QJsonValue(document.object()));}catch(const std::exception& error){emit failed(QString::fromUtf8(error.what()),path);}}
            }
            emit requestFinished();reply->deleteLater();
        });
    }
    void image(QString path,std::function<void(QByteArray)> callback) override {
        if(!path.startsWith('/')||path.startsWith("//")||path.contains('\\')||path.contains("://"))return;
        QNetworkRequest req(baseUrl.resolved(QUrl(path)));req.setTransferTimeout(10000);
        auto* reply=network.get(req);
        connect(reply,&QNetworkReply::finished,this,[this,reply,path,callback=std::move(callback)]{
            if(reply->error()==QNetworkReply::NoError)callback(reply->readAll());
            else emit failed("La captura adjunta ya no está disponible en la PC.",path);
            reply->deleteLater();
        });
    }
};
