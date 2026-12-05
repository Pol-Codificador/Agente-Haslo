#pragma once
#include <QJsonArray>
#include <QJsonObject>
#include <QSaveFile>
#include <QFile>
#include <QJsonDocument>
#include <QMutex>
#include <QMutexLocker>
#include <QString>
#include <concepts>
#include <memory>
#include <stdexcept>
#include <functional>
#include <vector>

namespace haslo {
inline void require(bool condition,const char* message) {
    if(!condition) throw std::invalid_argument(message);
}
struct TokenUsage {
    qint64 input=0, output=0;
    TokenUsage operator+(const TokenUsage& other) const {return {input+other.input,output+other.output};}
    qint64 total() const {return input+output;}
    friend QString describe(const TokenUsage& usage){return QString::number(usage.total())+" tokens";}
};
struct Tool {
    QString id,title,category,description,prompt,glyph;
    QJsonObject toJson() const {return {{"id",id},{"title",title},{"category",category},{"description",description},{"prompt",prompt},{"glyph",glyph}};}
    static Tool fromJson(const QJsonObject& o){return {o["id"].toString(),o["title"].toString(),o["category"].toString(),o["description"].toString(),o["prompt"].toString(),o["glyph"].toString()};}
};
template<class T> concept Persistable=requires(const T& value,QJsonObject json) {
    {value.toJson()} -> std::same_as<QJsonObject>;
    {T::fromJson(json)} -> std::same_as<T>;
};
template<Persistable T> class JsonRepository {
    QString path;
    mutable QMutex mutex;
public:
    explicit JsonRepository(QString file):path(std::move(file)){}
    void save(const std::vector<T>& values) {
        QMutexLocker guard(&mutex);
        QJsonArray array;for(const auto& value:values)array.append(value.toJson());
        QSaveFile file(path);if(!file.open(QIODevice::WriteOnly))throw std::runtime_error("No se pudo abrir el repositorio");
        const auto bytes=QJsonDocument(array).toJson();
        if(file.write(bytes)!=bytes.size()||!file.commit())throw std::runtime_error("No se pudo guardar el repositorio");
    }
    std::vector<T> load() const {
        QMutexLocker guard(&mutex);QFile file(path);if(!file.exists())return {};
        if(!file.open(QIODevice::ReadOnly))throw std::runtime_error("No se pudo leer el repositorio");
        QJsonParseError error;const auto json=QJsonDocument::fromJson(file.readAll(),&error);
        if(error.error!=QJsonParseError::NoError||!json.isArray())throw std::runtime_error("Repositorio inválido");
        std::vector<T> result;for(const auto& item:json.array())result.push_back(T::fromJson(item.toObject()));return result;
    }
};
enum class TaskState{Idle,Running,Completed,Failed};
class Task {
    TaskState current=TaskState::Idle;
public:
    virtual ~Task()=default;
    virtual std::unique_ptr<Task> clone() const=0;
    TaskState state() const {return current;}
    void begin(){require(current!=TaskState::Running,"La tarea ya está en ejecución");current=TaskState::Running;}
    void finish(bool success){require(current==TaskState::Running,"La tarea no está en ejecución");current=success?TaskState::Completed:TaskState::Failed;}
};
class ChatTask final:public Task {
public:
    std::unique_ptr<Task> clone() const override{return std::make_unique<ChatTask>(*this);}
};
// A covariant pointer is useful when cloning a concrete provider configuration.
class ProviderProfile {
public:
    virtual ~ProviderProfile()=default;
    virtual ProviderProfile* copy() const=0;
};
class LocalProviderProfile final:public ProviderProfile {
public:
    LocalProviderProfile* copy() const override{return new LocalProviderProfile(*this);}
};
class ICommand {
public:
    virtual ~ICommand()=default;
    virtual void execute()=0;
};
class CallbackCommand final:public ICommand {
    std::function<void()> action;
public:
    explicit CallbackCommand(std::function<void()> callback):action(std::move(callback)){}
    void execute() override{action();}
};
inline std::vector<Tool> defaultTools() {
    return {
        {"classroom","Tareas de Classroom","Académicas","Revisa tareas, anuncios y fechas de entrega.","Revisa mis tareas pendientes en Classroom.","▤"},
        {"dutic","Calendario DUTIC","Académicas","Consulta las actividades de tu calendario.","Revisa mis eventos de DUTIC para los próximos siete días.","▦"},
        {"calendar","Agenda de Google","Académicas","Revisa tus compromisos y horarios.","Consulta mi agenda de hoy.","▣"},
        {"pdf","Analizar un PDF","Académicas","Obtén resúmenes y explicaciones.","Quiero analizar un PDF. Pregúntame qué archivo.","▧"},
        {"materials","Descargar materiales","Académicas","Descarga documentos de tus cursos.","Quiero descargar materiales de Classroom. Pregúntame curso y archivo.","↓"},
        {"study","Recordatorios de estudio","Académicas","Organiza tus sesiones y entregas.","Quiero programar un recordatorio de estudio. Pregúntame cuándo y qué mensaje.","◷"},
        {"write","Crear archivos","Archivos","Genera documentos y código en tu proyecto.","Quiero crear un archivo. Pregúntame nombre, formato y contenido.","◇"},
        {"search","Buscar documentos","Archivos","Encuentra texto dentro de archivos.","Quiero buscar en mis documentos. Pregúntame qué texto.","⌕"},
        {"downloads","Descargas recientes","Archivos","Inspecciona tus archivos descargados.","Lista mis descargas recientes.","↓"},
        {"screen","Capturar pantalla","Computadora","Captura el monitor que selecciones.","Toma una captura de mi pantalla.","▱"},
        {"system","Estado de la computadora","Computadora","Consulta CPU, memoria y batería.","Consulta el estado de mi computadora.","◉"},
        {"apps","Abrir aplicaciones","Computadora","Trabaja con tus aplicaciones locales.","Quiero abrir una aplicación. Pregúntame cuál.","▣"},
        {"note","Guardar una nota","Memoria","Conserva información en el Segundo Cerebro.","Quiero guardar una nota. Pregúntame qué debo recordar.","▤"},
        {"recall","Buscar en memoria","Memoria","Recupera información guardada.","Quiero buscar en mi Segundo Cerebro. Pregúntame el tema.","⌕"},
        {"alert","Crear automatización","Automatizaciones","Programa un temporizador o vigilancia.","Quiero crear una automatización. Pregúntame qué debo vigilar.","⚡"}
    };
}
}
