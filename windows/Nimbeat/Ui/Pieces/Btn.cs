using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Automation.Provider;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;

namespace Nimbeat.Ui;

/// <summary>Qué es un botón para el lector de pantalla. Los que tienen estado lo dicen con <see cref="Btn.On"/>.</summary>
internal enum Role { Button, Link, Menu, Toggle, Check, Switch, Radio, Tab, Row }

/// <summary>
/// El botón de toda la app: los de <see cref="Controls"/>, las pestañas, los interruptores, las opciones y las filas que se tocan. Su plantilla no
/// trae estados: los colores se eligen aquí entre pinceles compartidos, así que se pueden cambiar con el botón en pantalla sin tocar sus
/// recursos (lo que en WinUI cierra la app).
/// </summary>
internal sealed partial class Btn : Button
{
    private const string Xaml = """
        <ControlTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" TargetType="Button">
          <ContentPresenter Background="{TemplateBinding Background}" BackgroundSizing="OuterBorderEdge" BorderBrush="{TemplateBinding BorderBrush}" BorderThickness="{TemplateBinding BorderThickness}"
            CornerRadius="{TemplateBinding CornerRadius}" Padding="{TemplateBinding Padding}" Content="{TemplateBinding Content}"
            HorizontalContentAlignment="{TemplateBinding HorizontalContentAlignment}" VerticalContentAlignment="{TemplateBinding VerticalContentAlignment}">MOTION</ContentPresenter>
        </ControlTemplate>
        """;
    private static readonly Lazy<ControlTemplate> Smooth = new(() => (ControlTemplate)XamlReader.Load(Xaml.Replace("MOTION", "<ContentPresenter.BackgroundTransition><BrushTransition Duration=\"0:0:0.15\"/></ContentPresenter.BackgroundTransition>")));
    private static readonly Lazy<ControlTemplate> Still = new(() => (ControlTemplate)XamlReader.Load(Xaml.Replace("MOTION", "")));

    private Action? click;
    private bool on, over;
    private Brush rest = Ambient.None, hover = Ambient.None, press = Ambient.None;
    private Brush? chosen;

    public Btn(UIElement? content, string label, Action? click, Role role = Role.Button)
    {
        Template = (Motion.On ? Smooth : Still).Value;
        (Content, Role, this.click) = (content, role, click);
        (MinWidth, MinHeight, Padding, BorderThickness, CornerRadius) = (0, 0, new(0), new(0), new(4));
        (HorizontalContentAlignment, VerticalContentAlignment, VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center, VerticalAlignment.Center);
        Controls.FocusRing(this, Ambient.App.Ink);
        if (label.Length > 0) AutomationProperties.SetName(this, label);
        Click += (_, _) => this.click?.Invoke();
        RegisterPropertyChangedCallback(IsPointerOverProperty, (_, _) => Paint());
        RegisterPropertyChangedCallback(IsPressedProperty, (_, _) => Paint());
        IsEnabledChanged += (_, _) => Paint();
        Loaded += (_, _) => Paint();   // antes de estar en pantalla, WinUI no avisa que se desactivó
        Paint();
    }

    public Role Role { get; }
    /// <summary>Encendido, elegido o marcado. Con <see cref="Mixed"/>, a medias.</summary>
    public bool On
    {
        get => on;
        set
        {
            if (on == value) return;
            on = value;
            Paint();
            (FrameworkElementAutomationPeer.FromElement(this) as Peer)?.Say();
            OnChanged?.Invoke();
        }
    }
    public bool Mixed { get; set; }
    /// <summary>Fuera del recorrido con flechas de <see cref="Rove"/>.</summary>
    public bool Alone { get; set; }
    /// <summary>Se aclara al pasar el mouse en vez de cambiar de color (los llenos).</summary>
    public bool Fades { get; set; }
    /// <summary>Oculto hasta que el mouse pasa por su fila o recibe el foco; lo decide quien lo contiene.</summary>
    public double Shown { get; set { field = value; Paint(); } } = 1;
    /// <summary>Se subraya al pasar el mouse.</summary>
    public TextBlock? Underlined { get; set; }
    /// <summary>Para lo que depende de <see cref="On"/> o del mouse y no es el fondo: la tinta del texto, el ícono.</summary>
    public Action<Btn>? Look { get; set { field = value; value?.Invoke(this); } }
    public event Action? OnChanged;
    public bool Over => over;

    /// <summary>Los fondos: en reposo, con el mouse encima, al presionar y, si tiene estado, encendido.</summary>
    public Btn Fill(Brush rest, Brush hover, Brush? press = null, Brush? on = null)
    {
        (this.rest, this.hover, this.press, chosen) = (rest, hover, press ?? hover, on);
        Paint();
        return this;
    }

    private void Paint()
    {
        over = IsPointerOver && IsEnabled;
        var lit = on && chosen != null;
        Background = lit ? chosen : IsPressed ? press : over ? hover : rest;
        Opacity = !IsEnabled ? 0.45 : Fades && over ? IsPressed ? 0.75 : 0.88 : Shown;
        if (Underlined != null) Underlined.TextDecorations = over ? Windows.UI.Text.TextDecorations.Underline : Windows.UI.Text.TextDecorations.None;
        Look?.Invoke(this);
    }

    /// <summary>Hace algo más al tocarlo, sea con el mouse, el teclado, el lector de pantalla o <see cref="Press"/>.</summary>
    public void Then(Action more) => click += more;

    /// <summary>Lo toca por código: lo mismo que un clic.</summary>
    public void Press() { if (IsEnabled) click?.Invoke(); }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(Btn owner) : ButtonAutomationPeer(owner), IToggleProvider, ISelectionItemProvider
    {
        private bool Chooses => owner.Role is Role.Radio or Role.Tab;
        private bool Toggles => owner.Role is Role.Toggle or Role.Check or Role.Switch;

        protected override object? GetPatternCore(PatternInterface pattern) => pattern switch
        {
            PatternInterface.Toggle => Toggles ? this : null,
            PatternInterface.SelectionItem => Chooses ? this : null,
            _ => base.GetPatternCore(pattern),
        };

        protected override AutomationControlType GetAutomationControlTypeCore() => owner.Role switch
        {
            Role.Link => AutomationControlType.Hyperlink, Role.Check => AutomationControlType.CheckBox, Role.Radio => AutomationControlType.RadioButton, Role.Tab => AutomationControlType.TabItem,
            Role.Row => AutomationControlType.ListItem, _ => AutomationControlType.Button,
        };

        protected override string GetClassNameCore() => owner.Role == Role.Switch ? "ToggleSwitch" : "Button";

        public ToggleState ToggleState => owner.Mixed ? ToggleState.Indeterminate : owner.On ? ToggleState.On : ToggleState.Off;
        public void Toggle() => owner.Press();
        public bool IsSelected => owner.On;
        public IRawElementProviderSimple? SelectionContainer => null;
        public void Select() => owner.Press();
        public void AddToSelection() => owner.Press();
        public void RemoveFromSelection() { }

        public void Say()
        {
            if (Toggles) RaisePropertyChangedEvent(TogglePatternIdentifiers.ToggleStateProperty, owner.On ? ToggleState.Off : ToggleState.On, ToggleState);
            else if (Chooses) RaisePropertyChangedEvent(SelectionItemPatternIdentifiers.IsSelectedProperty, !owner.On, owner.On);
        }
    }
}
